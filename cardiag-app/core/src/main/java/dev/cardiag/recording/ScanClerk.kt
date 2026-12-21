package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.DriveQuestions
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.ScanPlan
import dev.cardiag.scan.ScanInUseException
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStore
import dev.cardiag.scan.ScanWriter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owns the scans on storage: the only thread that touches [ScanStore] or a [ScanWriter]. Like the [DriveClerk], it takes
 * all its work, in order, from one queue, and asking it for something never waits. It decides which scan a press of Scan
 * goes on with (a new one, or the car's newest if it never finished) and builds its plan; the reader runs the plan.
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
        val engine: String,
        val rpm: Float?,
        val coolant: Float?,
        val boardVersion: Int,
        /** The engine computer's request id for a car the app knows; null sends the first check to every module. */
        val engineId: Int?,
    )

    /** A scan whose files are ready, handed to the reader. [heard] are reply ids its earlier answers came from. */
    class Ready(val plan: ScanPlan, val engine: String, val answers: Int, val firstCheck: String?, val heard: Set<Int>)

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
        class FirstCheck(val result: String, val asked: Int, val modules: List<Int>) : Job
        class Pause(val why: String, val asked: Int, val modules: List<Int>) : Job
        class Done(val firstCheck: String?, val asked: Int, val modules: List<Int>) : Job
        class DriveQuestionsFor(val token: Int, val ids: Set<Int>) : Job
        class DriveAsked(val car: String, val offByFault: Boolean) : Job
        class Settle(val done: CountDownLatch) : Job
        data object Quit : Job
    }

    /** Hands a ready scan to the reader; false when there is no board to run it. Set once, before [start]. */
    var toReader: (Ready) -> Boolean = { false }

    /** Asks the reader to pause the scan; false when there is no board. Set once, before [start]. */
    var pauseReader: (String) -> Boolean = { false }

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

    fun start() = thread.start()

    // ---- asked from other threads

    fun begin(start: Start) = jobs.put(Job.Begin(start))

    /** One message heard during a scan. Given up, and counted, if storage is far behind. */
    fun frame(tMs: Long, line: ByteArray) {
        if (framesWaiting.get() >= MOST_WAITING) { lost.incrementAndGet(); return }
        framesWaiting.incrementAndGet()
        jobs.put(Job.Frame(tMs, line))
    }

    fun answered(a: Answer) = jobs.put(Job.Answered(a))
    fun firstCheck(result: String, asked: Int, modules: List<Int>) = jobs.put(Job.FirstCheck(result, asked, modules))
    fun pause(why: String, asked: Int, modules: List<Int>) = jobs.put(Job.Pause(why, asked, modules))
    /** The scan is over. Open so a test can stand in a clerk that answers at once, as this one's thread may. */
    open fun done(firstCheck: String?, asked: Int, modules: List<Int>) = jobs.put(Job.Done(firstCheck, asked, modules))

    /** A drive of the car broadcasting [ids] would like to ask: its questions are built here and handed to the reader. */
    fun driveQuestions(token: Int, ids: Set<Int>) = jobs.put(Job.DriveQuestionsFor(token, ids))

    /** A drive's asking of [car] ended, [offByFault] or still on (see [ScanStore.driveAsked]). */
    fun driveAsked(car: String, offByFault: Boolean) = jobs.put(Job.DriveAsked(car, offByFault))

    val backlog: Int get() = framesWaiting.get()

    fun settle() {
        val done = CountDownLatch(1)
        jobs.put(Job.Settle(done))
        done.await()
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
                handle(job)
            } catch (_: Exception) {
                // IOException from storage, or a scan folder that is not what it should be
                failed()
            }
            if (job is Job.Settle) job.done.countDown()
        }
        closeQuietly()
    }

    private fun handle(job: Job) {
        when (job) {
            is Job.Begin -> open(job.start)
            is Job.Frame -> writer?.frame(job.tMs - zero, job.line)
            is Job.Answered -> writer?.answer(job.answer.let { Answer(it.request, it.outcome, it.code, it.declared, it.bytes, it.atMs - zero, it.from) })
            is Job.FirstCheck -> {
                writer?.info { it.copy(firstCheck = job.result, asked = job.asked, modules = hex(job.modules)) }
                // a scan whose first check passed turns asking during drives on again, if faults had turned it off
                if (job.result == ScanRun.PASSED) car?.let { c -> drivesOnly { store.setAskingOff(c, false) } }
            }
            is Job.DriveQuestionsFor -> toDriveReader(drivesOnly { driveReady(job) } ?: DriveReady(job.token, null, null, false))
            is Job.DriveAsked -> drivesOnly { store.driveAsked(job.car, job.offByFault) }
            is Job.Pause -> end("paused: ${job.why}", null, job.asked, job.modules)
            is Job.Done -> {
                end(DONE, job.firstCheck, job.asked, job.modules)
                val passed = job.firstCheck == null || !job.firstCheck.startsWith("failed")
                // a scan with the engine running exists, unless its first check failed and it asked nothing
                val idleScan = car?.let { c -> store.list(c).any { it.engine == RUNNING && it.firstCheck?.startsWith("failed") != true } } ?: true
                state.update { it.copy(next = if (passed && !idleScan) START_THE_ENGINE else null) }
            }
            is Job.Settle, Job.Quit -> Unit
        }
    }

    /** Storage failing for a drive's sake says nothing about the scan: it is not paused for it. */
    private inline fun <T> drivesOnly(block: () -> T): T? = try { block() } catch (_: Exception) { null }

    /**
     * The newest scan of each engine state (done, or paused with answers; never one whose first check failed) feeds the
     * drive's questions. Only the rows a drive could ask, and the VIN's, are kept of each.
     */
    private fun driveReady(job: Job.DriveQuestionsFor): DriveReady {
        val car = store.carFor(job.ids)
        if (store.askingOff(car)) return DriveReady(job.token, car, null, true)
        val all = store.list(car).filter { it.firstCheck?.startsWith("failed") != true }
        val feeds = listOf(ScanRun.OFF, ScanRun.RUNNING).mapNotNull { engine ->
            all.asSequence().filter { it.engine == engine && (it.status == DONE || it.status.startsWith("paused")) }
                .map { it to store.answers(it.id).filter(DriveQuestions::keep) }
                .firstOrNull { (info, kept) -> info.status == DONE || kept.isNotEmpty() }?.second
        }
        val questions = if (feeds.isEmpty()) null else DriveQuestions(feeds).takeUnless { it.isEmpty }
        return DriveReady(job.token, car, questions, false)
    }

    /** The car's newest scan goes on if it never finished; otherwise a new one starts. */
    private fun open(s: Start) {
        closeQuietly()
        val car = store.carFor(s.ids)
        this.car = car
        val newest = store.list(car).firstOrNull()
        // asking off for the car is turned on again only by a first check that passes: a paused scan that skipped it is
        // not continued then, a new one is started with it
        val skipsCheck = newest?.firstCheck == NOT_NEEDED && store.askingOff(car)
        val ready = try {
            if (newest != null && newest.status != DONE && !skipsCheck) resume(newest, s) else create(car, s)
        } catch (_: ScanInUseException) {
            // being shared: it stays as it was on storage, and goes on when Continue is pressed again
            scanId = null
            state.update { it.copy(running = false, status = "paused: $SHARING") }
            return
        }
        if (!toReader(ready)) {
            end("paused: unplugged", null, ready.plan.asked, ready.plan.modules)
            state.update { it.copy(running = false, status = "paused: unplugged") }
        }
    }

    private fun create(car: String, s: Start): Ready {
        val needed = !store.firstCheckPassed(car) || store.askingOff(car)
        val startedAt = wallClock()
        val info = ScanInfo(
            id = "", car = car, startedAtMs = startedAt, engine = s.engine, rpm = s.rpm, coolant = s.coolant,
            boardVersion = s.boardVersion, firstCheck = if (needed) null else NOT_NEEDED,
        )
        val w = store.create(info)
        writer = w
        scanId = w.id
        state.update { it.copy(open = w.id) }
        zero = now()
        lost.set(0)
        return Ready(ScanPlan(needed, s.engineId), s.engine, 0, info.firstCheck, emptySet())
    }

    private fun resume(info: ScanInfo, s: Start): Ready {
        val notes = mutableListOf<String>()
        var answers = store.answers(info.id)
        val withCheck = info.firstCheck != NOT_NEEDED
        if (info.firstCheck == null && answers.isNotEmpty()) {
            // stopped before the first check had its verdict: it is asked again, from the start
            val moved = store.setAside(info.id, 0)
            notes += "first check asked again: it stopped before its verdict; $moved rows set aside"
            answers = emptyList()
        }
        val plan = ScanPlan.resume(withCheck, s.engineId, answers)
        if (plan.resumedAnswers < answers.size) {
            val moved = store.setAside(info.id, plan.resumedAnswers)
            notes += "$moved rows after answer ${plan.resumedAnswers} did not fit the plan: set aside in results-set-aside.csv, asked again"
        }
        val kept = answers.take(plan.resumedAnswers)
        val w = store.reopen(info.id)
        writer = w
        scanId = info.id
        state.update { it.copy(open = info.id) }
        zero = now() - (wallClock() - info.startedAtMs)
        lost.set(0)
        val engineNow = if (s.rpm != null) "${s.engine} (${s.rpm.toInt()} rpm)" else s.engine
        notes += "resumed after answer ${kept.size}, engine $engineNow, board ${s.boardVersion}"
        w.info { it.copy(status = RUNNING_STATUS, notes = it.notes + notes) }
        val heard = kept.mapNotNull { a -> a.from.takeIf { it >= 0 } }.toSet() + plan.modules.map { it + 8 }
        return Ready(plan, info.engine, kept.count { it.outcome == Outcome.ANSWERED }, info.firstCheck, heard)
    }

    /** Saves the scan's status and closes it. Works on a writer that failed too, by opening the scan again. */
    private fun end(status: String, firstCheck: String?, asked: Int?, modules: List<Int>?) {
        val id = scanId ?: return
        val missed = lost.getAndSet(0)
        val w = writer ?: try { store.reopen(id) } catch (_: Exception) { null }
        writer = null
        try {
            w?.info {
                it.copy(
                    status = status, asked = asked ?: it.asked, modules = modules?.let(::hex) ?: it.modules,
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
        state.update { it.copy(running = false, status = "paused: $STORAGE") }
        if (!pauseReader(STORAGE)) try { end("paused: $STORAGE", null, null, null) } catch (_: Exception) { scanId = null }
    }

    private fun closeQuietly() {
        try { writer?.close() } catch (_: Exception) { /* already failing */ }
        writer = null
        state.update { it.copy(open = null) }
    }

    private fun hex(modules: List<Int>) = modules.map { "%03X".format(it) }

    companion object {
        const val DONE = "done"
        const val RUNNING_STATUS = "running"
        const val RUNNING = "running"
        const val NOT_NEEDED = "not needed"
        const val STORAGE = "storage"
        const val SHARING = "sharing"
        const val START_THE_ENGINE = "Start the engine and scan again"

        /** About a minute of a busy bus. */
        private const val MOST_WAITING = 20_000
    }
}
