package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.DriveQuestions
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import dev.cardiag.asking.ScanPlan
import dev.cardiag.asking.VinMask
import dev.cardiag.scan.engineIdOf
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInUseException
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStatus
import dev.cardiag.scan.ScanStore
import dev.cardiag.scan.ScanWriter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owns the scans on storage: the only thread that touches [ScanStore] or a [ScanWriter]. Like the [DriveClerk], it takes
 * all its work, in order, from one queue, and asking it for something never waits. A new scan session is always a new
 * scan; Continue and the long sweep go on with the scan the user chose, only on the same car (D54). It builds the plan;
 * the reader runs it.
 */
internal open class ScanClerk(
    private val store: ScanStore,
    private val now: () -> Long,
    private val wallClock: () -> Long,
    private val state: MutableStateFlow<ScanState>,
) {
    /** What a press of Scan knew, read from the car at that moment. */
    class Start(
        val ids: Set<Int>,
        val engine: ScanEngine,
        val rpm: Float?,
        val coolant: Float?,
        val boardVersion: Int,
        /** The engine computer's request id for a car the app knows; null sends the first check to every module. */
        val engineId: Int?,
        /** The stopped scan to go on with; null for a new scan (D54). */
        val scan: String? = null,
        /** Go on into the scan's optional long sweep (D54). */
        val longSweep: Boolean = false,
        /** The reader's number for this start; a pause asked for from here carries it back ([pauseReader]). */
        val number: Int = 0,
    )

    /**
     * A scan whose files are ready, handed to the reader. [heard] are reply ids its earlier answers came from. With [vin],
     * the car must first give the same VIN when asked [vinAsk] again, the question that gave it before (D54).
     */
    class Ready(
        val plan: ScanPlan, val engine: ScanEngine, val answers: Int, val firstCheck: FirstCheck?, val heard: Set<Int>,
        val id: String, val vin: ByteArray? = null, val vinAsk: Request? = null,
    )

    /**
     * What a drive may ask the car ([token] names the drive's request): its questions, or null when there is nothing to
     * ask. [offForCar] when asking is off for the car until a new scan passes its first check. [car] is null when storage
     * failed.
     */
    class DriveReady(val token: Int, val car: String?, val questions: DriveQuestions?, val offForCar: Boolean)

    private sealed interface Job {
        class Begin(val start: Start) : Job
        class Frame(val tMs: Long, val line: ByteArray) : Job
        class Answered(val answer: Answer) : Job
        class Checked(val result: FirstCheck, val asked: Int, val modules: List<Int>) : Job
        class Pause(val why: PauseWhy, val asked: Int, val modules: List<Int>) : Job
        class Done(val firstCheck: FirstCheck.Failed?, val asked: Int, val modules: List<Int>) : Job
        class Repause(val id: String, val why: PauseWhy) : Job
        class DriveQuestionsFor(val token: Int, val ids: Set<Int>) : Job
        class DriveAsked(val car: String, val offByFault: Boolean) : Job
        class Settle(val done: CountDownLatch) : Job
        data object Quit : Job
    }

    /** Hands a ready scan to the reader; false when there is no board to run it. Set once, before [start]. */
    var toReader: (Ready) -> Boolean = { false }

    /** Asks the reader to pause the scan; false when there is no board. Set once, before [start]. */
    var pauseReader: (why: PauseWhy, start: Int) -> Boolean = { _, _ -> false }

    /** Hands a drive's questions to the reader. Set once, before [start]. */
    var toDriveReader: (DriveReady) -> Unit = {}

    private val jobs = LinkedBlockingQueue<Job>()
    private val framesWaiting = AtomicInteger()
    private val lost = AtomicInteger()
    private val thread = Thread(::work, "scan clerk")

    // ---- the clerk's own thread only
    private var writer: ScanWriter? = null
    /** The scan being written, kept after a failed writer so that its status can still be saved. */
    private var scanId: String? = null
    private var car: String? = null
    /** The monotonic time of the scan's start: raw times and answer times count from it, across resumes. */
    private var zero = 0L
    /** [Start.number] of the scan in hand. */
    private var startNumber = 0

    fun start() = thread.start()

    // ---- asked from other threads

    /** Open so a test can hold the clerk back, as a slow phone's storage does. */
    open fun begin(start: Start) = jobs.put(Job.Begin(start))

    /** One message heard during a scan. Given up, and counted, if storage is far behind. */
    fun frame(tMs: Long, line: ByteArray) {
        if (framesWaiting.get() >= MOST_WAITING) { lost.incrementAndGet(); return }
        framesWaiting.incrementAndGet()
        jobs.put(Job.Frame(tMs, line))
    }

    fun answered(a: Answer) = jobs.put(Job.Answered(a))
    fun firstCheck(result: FirstCheck, asked: Int, modules: List<Int>) = jobs.put(Job.Checked(result, asked, modules))
    fun pause(why: PauseWhy, asked: Int, modules: List<Int>) = jobs.put(Job.Pause(why, asked, modules))
    /** The scan is over, or stopped for good by a failed first check. Open so a test can stand in a clerk that answers at once, as this one's thread may. */
    open fun done(failed: FirstCheck.Failed?, asked: Int, modules: List<Int>) = jobs.put(Job.Done(failed, asked, modules))

    /** A scan already paused learns its real reason ([ScanRun.detached]); its status on storage changes, nothing else. */
    fun repause(id: String, why: PauseWhy) = jobs.put(Job.Repause(id, why))

    /** A drive of the car broadcasting [ids] would like to ask: its questions are built here and handed to the reader. */
    fun driveQuestions(token: Int, ids: Set<Int>) = jobs.put(Job.DriveQuestionsFor(token, ids))

    /** A drive's asking of [car] ended, [offByFault] or still on (see [ScanStore.driveAsked]). */
    fun driveAsked(car: String, offByFault: Boolean) = jobs.put(Job.DriveAsked(car, offByFault))

    val backlog: Int get() = framesWaiting.get()

    /** Waits until everything asked so far is done, at most [timeoutMs]; false if it was not done by then. */
    fun settle(timeoutMs: Long = SETTLE_MS): Boolean {
        val done = CountDownLatch(1)
        jobs.put(Job.Settle(done))
        return done.await(timeoutMs, TimeUnit.MILLISECONDS)
    }

    /** Ends the thread. A scan still open keeps the status "running" on storage, so the next Scan goes on with it. */
    fun quit() {
        jobs.put(Job.Quit)
        thread.join()
    }

    // ---- everything below runs on the clerk's own thread

    private fun work() {
        while (true) {
            val job = jobs.take()
            if (job is Job.Quit) break
            if (job is Job.Frame) framesWaiting.decrementAndGet()
            try {
                clerkJob("a scan's job", storage = ::failed, fault = ::failed) { handle(job) }
            } finally {
                if (job is Job.Settle) job.done.countDown()
            }
        }
        closeQuietly()
    }

    private fun handle(job: Job) {
        when (job) {
            is Job.Begin -> open(job.start)
            is Job.Frame -> writer?.frame(since(job.tMs), job.line)
            is Job.Answered -> writer?.answer(job.answer.let { Answer(it.request, it.outcome, it.code, it.declared, it.bytes, since(it.atMs), it.from) })
            is Job.Checked -> {
                writer?.info { it.copy(firstCheck = job.result, asked = job.asked, modules = hex(job.modules)) }
                // a scan whose first check passed turns asking during drives on again, if faults had turned it off
                if (job.result == FirstCheck.Passed) car?.let { c -> drivesOnly { store.setAskingOff(c, false) } }
            }
            is Job.DriveQuestionsFor -> toDriveReader(drivesOnly { driveReady(job) } ?: DriveReady(job.token, null, null, false))
            is Job.DriveAsked -> drivesOnly { store.driveAsked(job.car, job.offByFault) }
            is Job.Pause -> end(ScanStatus.Paused(job.why), null, job.asked, job.modules)
            is Job.Done -> end(ScanStatus.Done, job.firstCheck, job.asked, job.modules)
            is Job.Repause -> if (scanId == null) store.reopen(job.id).use { w ->
                w.info { if (it.status is ScanStatus.Paused) it.copy(status = ScanStatus.Paused(job.why)) else it }
            }
            is Job.Settle, Job.Quit -> Unit
        }
    }

    /** A time on the scan's own clock; never negative. */
    private fun since(tMs: Long) = (tMs - zero).coerceAtLeast(0)

    /** Storage failing for a drive's sake says nothing about the scan: it is not paused for it. */
    private inline fun <T> drivesOnly(block: () -> T): T? = try { block() } catch (_: Exception) { null }

    /**
     * The newest scan of each engine state (done, or paused with answers; never one whose first check failed) feeds the
     * drive's questions. Only the rows a drive could ask, and the VIN's, are kept of each.
     */
    private fun driveReady(job: Job.DriveQuestionsFor): DriveReady {
        val car = store.carFor(job.ids)
        if (store.askingOff(car)) return DriveReady(job.token, car, null, true)
        val all = store.list(car).filter { it.firstCheck !is FirstCheck.Failed }
        val feeds = listOf(ScanEngine.OFF, ScanEngine.RUNNING).mapNotNull { engine ->
            all.asSequence().filter { it.engine == engine && it.status.settled }
                .map { info -> info to buildList { store.eachAnswer(info.id) { if (DriveQuestions.keep(it)) add(it) } } }
                .firstOrNull { (info, kept) -> info.status == ScanStatus.Done || kept.isNotEmpty() }?.second
        }
        val questions = if (feeds.isEmpty()) null else DriveQuestions(feeds).takeUnless { it.isEmpty }
        return DriveReady(job.token, car, questions, false)
    }

    /** A new scan, or (D54) the stopped scan the user chose, only on the same car. */
    private fun open(s: Start) {
        startNumber = s.number
        closeQuietly()
        val car = store.carFor(s.ids)
        this.car = car
        val scans = store.list(car)
        val askingOff = store.askingOff(car)
        val chosen = s.scan?.let { id -> scans.firstOrNull { it.id == id } }
        if (s.scan != null && chosen == null) {
            // not among this car's scans: another car is plugged in (its car key differs), or the scan is gone
            state.update { it.copy(running = false, why = ScanRefusal.OTHER_CAR) }
            return
        }
        val ready = try {
            if (chosen != null) resume(chosen, s)
            else create(car, s, needed = askingOff || scans.none { it.firstCheck == FirstCheck.Passed })
        } catch (_: ScanInUseException) {
            // being shared: it stays as it was on storage, and goes on when Continue is pressed again
            scanId = null
            state.update { it.copy(running = false, status = ScanStatus.Paused(PauseWhy.SHARING)) }
            return
        }
        if (!toReader(ready)) {
            val unplugged = ScanStatus.Paused(PauseWhy.UNPLUGGED)
            end(unplugged, null, ready.plan.asked, ready.plan.modules)
            state.update { it.copy(running = false, status = unplugged) }
        }
    }

    /** A first check is [needed] unless some scan of the car passed one and asking is on. */
    private fun create(car: String, s: Start, needed: Boolean): Ready {
        val startedAt = wallClock()
        val info = ScanInfo(
            id = "", car = car, startedAtMs = startedAt, engine = s.engine, rpm = s.rpm, coolant = s.coolant,
            boardVersion = s.boardVersion, firstCheck = if (needed) null else FirstCheck.NotNeeded,
            engineId = s.engineId?.let { "%03X".format(it) },
        )
        val w = store.create(info)
        writer = w
        scanId = w.id
        state.update { it.copy(open = w.id) }
        zero = now()
        lost.set(0)
        return Ready(ScanPlan(needed, s.engineId), s.engine, 0, info.firstCheck, emptySet(), w.id)
    }

    private fun resume(info: ScanInfo, s: Start): Ready {
        val notes = mutableListOf<String>()
        var answers = store.answers(info.id)
        // the same car (D54): the question that gave the scan its VIN is asked again; without one, the car key alone decides
        val vinAnswer = answers.firstOrNull { VinMask.vinOf(it) != null }
        val withCheck = info.firstCheck != FirstCheck.NotNeeded
        val engineId = engineIdOf(info, answers)
        if (info.firstCheck == null && answers.isNotEmpty()) {
            // stopped before the first check had its verdict: it is asked again, from the start
            val moved = store.setAside(info.id, 0)
            notes += "first check asked again: it stopped before its verdict; $moved rows set aside"
            answers = emptyList()
        }
        val longSweep = info.longSweep || s.longSweep
        val plan = ScanPlan.resume(withCheck, engineId, answers, longSweep)
        if (plan.resumedAnswers < answers.size) {
            val moved = store.setAside(info.id, plan.resumedAnswers)
            notes += "$moved rows after answer ${plan.resumedAnswers} did not fit the plan: set aside in results-set-aside.csv, asked again"
        }
        val kept = answers.take(plan.resumedAnswers)
        val w = store.reopen(info.id)
        writer = w
        scanId = info.id
        state.update { it.copy(open = info.id) }
        // the scan's clock goes on from where it stopped: past the pause by the phone's clock, but never back if that clock was set back
        zero = now() - maxOf(wallClock() - info.startedAtMs, info.elapsedMs, kept.lastOrNull()?.atMs ?: 0, 0)
        lost.set(0)
        val engineNow = if (s.rpm != null) "${s.engine.stored} (${s.rpm.toInt()} rpm)" else s.engine.stored
        notes += if (s.longSweep && !info.longSweep) "long sweep started after answer ${kept.size}, engine $engineNow, board ${s.boardVersion}"
        else "resumed after answer ${kept.size}, engine $engineNow, board ${s.boardVersion}"
        w.info { it.copy(status = ScanStatus.Running, notes = it.notes + notes, longSweep = longSweep) }
        val heard = kept.mapNotNull { a -> a.from.takeIf { it >= 0 } }.toSet() + plan.modules.map { it + 8 }
        return Ready(
            plan, info.engine, kept.count { it.outcome == Outcome.ANSWERED }, info.firstCheck, heard, info.id,
            vinAnswer?.let(VinMask::vinOf), vinAnswer?.request,
        )
    }

    /** Saves the scan's status and closes it. Works on a writer that failed too, by opening the scan again. */
    private fun end(status: ScanStatus, firstCheck: FirstCheck?, asked: Int?, modules: List<Int>?) {
        val id = scanId ?: return
        val missed = lost.getAndSet(0)
        val w = writer ?: try { store.reopen(id) } catch (_: Exception) { null }
        writer = null
        try {
            w?.info {
                it.copy(
                    status = status, asked = asked ?: it.asked, modules = modules?.let(::hex) ?: it.modules, elapsedMs = since(now()),
                    firstCheck = firstCheck ?: it.firstCheck,
                    notes = if (missed > 0) it.notes + "$missed messages not saved: storage was behind" else it.notes,
                )
            }
        } finally {
            w?.close()
            state.update { it.copy(open = null) }
        }
        scanId = null
    }

    /** Storage refused: the scan pauses, and says why. The reader stops asking. */
    private fun failed() {
        closeQuietly()
        val storage = ScanStatus.Paused(PauseWhy.STORAGE)
        state.update { it.copy(running = false, status = storage) }
        if (!pauseReader(PauseWhy.STORAGE, startNumber)) try { end(storage, null, null, null) } catch (_: Exception) { scanId = null }
    }

    private fun closeQuietly() {
        try { writer?.close() } catch (_: Exception) { /* already failing */ }
        writer = null
        state.update { it.copy(open = null) }
    }

    private fun hex(modules: List<Int>) = modules.map { "%03X".format(it) }
}
