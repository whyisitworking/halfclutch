package dev.cardiag.recording

import dev.cardiag.drive.AskingSummary
import dev.cardiag.drive.DriveLifecycle
import dev.cardiag.drive.DriveLifecycle.Effect
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.DriveWriter
import dev.cardiag.drive.Gap
import dev.cardiag.drive.Mark
import dev.cardiag.drive.Source
import dev.cardiag.live.Flag
import dev.cardiag.live.markedByYou
import dev.cardiag.words.wav
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.concurrent.thread

/** Messages a clerk holds for storage before it gives more up: about twenty seconds of a busy bus. */
internal const val MOST_WAITING = 20_000

/** How long [DriveClerk.settle] and [ScanClerk.settle] wait at most. */
internal const val SETTLE_MS = 10_000L

private val log: Logger = Logger.getLogger("dev.cardiag.recording")

/**
 * How both clerks do one job. Storage refusing (IOException) is a storage failure: [storage] ends what is being
 * written, and the screens say so. Anything else is a fault in the app, not in storage; it is logged, and [fault] ends
 * what is being written too, since its files can no longer be trusted. Either way the clerk's thread goes on, so nobody
 * waiting on it ([DriveClerk.settle], [ScanClerk.settle]) is left waiting.
 */
internal inline fun clerkJob(what: String, storage: () -> Unit, fault: () -> Unit, job: () -> Unit) {
    try {
        job()
    } catch (_: IOException) {
        storage()
    } catch (e: Exception) {
        log.log(Level.WARNING, "$what failed", e)
        fault()
    }
}

/**
 * Owns the drive being recorded: when it starts and ends, and everything written to storage. It has
 * one thread and takes all its work, in order, from one queue, so nothing here needs a lock. Asking
 * it for something never waits: when storage falls too far behind, messages are given up instead,
 * and the gap is written down. It does nothing until [start].
 */
internal class DriveClerk(
    private val store: DriveStore,
    private val now: () -> Long,
    private val wallClock: () -> Long,
    private val state: MutableStateFlow<RecorderState>,
) {
    private sealed interface Job {
        val tMs: Long
        class Frame(override val tMs: Long, val line: ByteArray) : Job
        class Plugged(override val tMs: Long, val version: Int, val source: Source) : Job
        class Unplugged(override val tMs: Long) : Job
        class Record(override val tMs: Long) : Job
        class Stop(override val tMs: Long) : Job
        class MarkNow(override val tMs: Long, val atMs: Long) : Job
        class Words(override val tMs: Long, val atMs: Long, val samples: ShortArray) : Job
        class Motion(override val tMs: Long, val values: String) : Job
        class Lost(override val tMs: Long, val fromMs: Long) : Job
        class DroppedByBoard(override val tMs: Long) : Job
        class Damaged(override val tMs: Long) : Job
        class Asking(override val tMs: Long, val driveId: String, val summary: AskingSummary) : Job
        class Settle(override val tMs: Long, val done: CountDownLatch) : Job
        class Quit(override val tMs: Long) : Job
    }

    private val jobs = LinkedBlockingQueue<Job>()
    private val framesWaiting = AtomicInteger()
    /** When messages began to be given up, or -1. */
    private val lostFrom = AtomicLong(-1)
    private val thread = Thread(::work, "clerk")
    private val life = DriveLifecycle()
    private var writer: DriveWriter? = null
    /** When the current drive began; every stored time counts from here. */
    private var zero = 0L
    private var awayFrom = 0L
    private var awayWhy = ""
    private var lastId: String? = null
    private var boardVersion = 0
    /** Where messages come from now; null while there is no board. */
    private var source: Source? = null

    /** A drive is being recorded, so messages are wanted. */
    @Volatile var wantsFrames = false
        private set

    /** The user's marks, for the paper. */
    @Volatile var flags = emptyList<Flag>()
        private set

    fun start() = thread.start()

    // ---- asked from other threads

    fun record() = jobs.put(Job.Record(now()))
    fun stop() = jobs.put(Job.Stop(now()))
    fun mark(atMs: Long = now()) = jobs.put(Job.MarkNow(now(), atMs))
    fun words(atMs: Long, samples: ShortArray) = jobs.put(Job.Words(now(), atMs, samples))
    fun plugged(version: Int, demo: Boolean) = jobs.put(Job.Plugged(now(), version, if (demo) Source.DEMO else Source.BOARD))
    fun unplugged() = jobs.put(Job.Unplugged(now()))
    fun damagedLine() { if (wantsFrames) jobs.put(Job.Damaged(now())) }
    fun boardDroppedFrames() { if (wantsFrames) jobs.put(Job.DroppedByBoard(now())) }

    /** How the asking of drive [driveId] stands; the newest is kept in its notes. Given up once that drive has ended. */
    fun asking(driveId: String, summary: AskingSummary) = jobs.put(Job.Asking(now(), driveId, summary))

    /** One row of motion readings, without its time. */
    fun motion(values: String) { if (wantsFrames && backlog < MOST_WAITING) jobs.put(Job.Motion(now(), values)) }

    val backlog: Int get() = framesWaiting.get()

    /** One message, which the clerk keeps. Returns false if storage is too far behind and it was lost. */
    fun frame(tMs: Long, line: ByteArray): Boolean {
        if (backlog >= MOST_WAITING) {
            lostFrom.compareAndSet(-1, tMs)
            return false
        }
        val from = lostFrom.getAndSet(-1)
        if (from >= 0) jobs.put(Job.Lost(tMs, from))
        framesWaiting.incrementAndGet()
        jobs.put(Job.Frame(tMs, line))
        return true
    }

    /** Waits until everything asked so far is done, at most [timeoutMs]; false if it was not done by then. */
    fun settle(timeoutMs: Long = SETTLE_MS): Boolean {
        val done = CountDownLatch(1)
        jobs.put(Job.Settle(now(), done))
        return done.await(timeoutMs, TimeUnit.MILLISECONDS)
    }

    /** Saves what is being recorded and ends the thread. */
    fun quit() {
        jobs.put(Job.Quit(now()))
        thread.join()
    }

    // ---- everything below runs on the clerk's own thread

    private fun work() {
        // finding them is quick and must come before any new drive; repairing a long one is slow
        val unfinished = store.unfinished()
        if (unfinished.isNotEmpty()) thread(name = "repair") {
            unfinished.forEach { store.repair(it) }
            drivesChanged()
        }
        while (true) {
            // asleep unless something happens, except during a drive
            val job = if (life.state == DriveLifecycle.State.Idle) jobs.take() else jobs.poll() ?: gather()
            if (job is Job.Quit) break
            if (job is Job.Frame) framesWaiting.decrementAndGet()
            val t = job?.tMs ?: now()
            try {
                clerkJob("a drive's job", storage = { giveUp(fault = false) }, fault = { giveUp(fault = true) }) {
                    if (job != null) handle(job, t)
                    act(life.tick(t), t)
                    writer?.let { keep(it, t) }
                }
            } finally {
                if (job is Job.Settle) job.done.countDown()
            }
        }
        closeQuietly()
    }

    /** During a drive messages come a thousand times a second. Resting a moment takes them in handfuls instead of waking for each. */
    private fun gather(): Job? {
        Thread.sleep(GATHER_MS)
        return jobs.poll(TICK_MS, TimeUnit.MILLISECONDS)
    }

    /** A moment ago may have been just before the drive began. */
    private fun sinceStart(atMs: Long) = (atMs - zero).coerceAtLeast(0)

    private fun drivesChanged() = state.update { it.copy(drives = it.drives + 1) }

    private fun keep(drive: DriveWriter, t: Long) {
        drive.tick(t - zero)
        if (drive.storageLow != state.value.storageLow) state.update { it.copy(storageLow = drive.storageLow) }
    }

    private fun handle(job: Job, t: Long) {
        when (job) {
            is Job.Frame -> {
                life.traffic(t)
                if (t >= zero) writer?.frame(t - zero, job.line, job.line.size)
            }
            is Job.Plugged -> {
                boardVersion = job.version
                source = job.source
                if (writer == null) flags = emptyList() // a new connection, a clean paper
                act(life.plugged(job.source, t), t)
            }
            is Job.Unplugged -> { source = null; act(life.unplugged(t), t) }
            is Job.Record -> source?.let { act(life.record(it, t), t) }
            is Job.Stop -> act(life.stop(t), t)
            is Job.MarkNow -> writer?.let {
                it.mark(Mark(sinceStart(job.atMs), by = "you", kind = "button"))
                flags = flags.takeLast(KEPT_FLAGS) + markedByYou(job.atMs)
                state.update { s -> s.copy(marks = s.marks + 1) }
            }
            // the drive may have ended while the driver was still speaking
            is Job.Words -> lastId?.let {
                try {
                    store.saveWords(it, sinceStart(job.atMs), wav(job.samples))
                    state.update { s -> s.copy(words = s.words + 1) }
                } catch (_: IOException) {
                    state.update { s -> s.copy(wordsLost = s.wordsLost + 1) } // the drive matters more, and goes on
                }
            }
            is Job.Motion -> writer?.motion("${t - zero},${job.values}")
            is Job.Lost -> writer?.gap(Gap(job.fromMs - zero, t - zero, "lost"))
            is Job.DroppedByBoard -> writer?.boardDroppedFrames()
            is Job.Damaged -> writer?.damaged()
            is Job.Asking -> writer?.takeIf { it.id == job.driveId }?.asking(job.summary)
            is Job.Settle, is Job.Quit -> Unit
        }
    }

    private fun act(effect: Effect?, t: Long) {
        when (effect) {
            Effect.START -> {
                zero = t
                lostFrom.set(-1)
                writer = store.create(wallClock(), boardVersion, demo = source == Source.DEMO).also { lastId = it.id }
                state.update { it.copy(marks = 0, words = 0, wordsLost = 0) }
                showRecording()
            }
            Effect.CONTINUE -> {
                val drive = writer ?: store.reopen(checkNotNull(lastId)).also { writer = it }
                drive.gap(Gap(awayFrom - zero, t - zero, awayWhy))
                showRecording()
            }
            Effect.PAUSE -> {
                awayFrom = t
                awayWhy = "cable"
                state.update { it.copy(paused = true) }
            }
            Effect.END -> {
                wantsFrames = false
                val lost = lostFrom.getAndSet(-1)
                if (lost >= 0) writer?.gap(Gap(lost - zero, t - zero, "lost"))
                awayFrom = life.endedAtMs
                awayWhy = "stopped"
                writer?.close()
                writer = null
                state.update { it.copy(recording = false, paused = false, driveId = null, drives = it.drives + 1, savedMs = awayFrom - zero, storageLow = false) }
            }
            null -> Unit
        }
    }

    private fun showRecording() {
        wantsFrames = true
        state.update { it.copy(recording = true, demoDrive = source == Source.DEMO, driveId = lastId, paused = false, sinceMs = zero, savedMs = null, storageFailed = false, appFault = false) }
    }

    /**
     * Storage refused, or ([fault]) the app failed: end the drive and say which; a fault is also written in its notes.
     * Nothing to end (no drive), nothing is said.
     */
    private fun giveUp(fault: Boolean) {
        if (writer == null && life.state == DriveLifecycle.State.Idle) return
        wantsFrames = false
        life.abandon()
        if (fault) try { writer?.endedByFault() } catch (_: Exception) { /* closed as it is */ }
        closeQuietly()
        state.update {
            it.copy(recording = false, paused = false, driveId = null, drives = it.drives + 1, storageLow = false, storageFailed = !fault, appFault = fault)
        }
    }

    private fun closeQuietly() {
        try { writer?.close() } catch (_: Exception) { /* already being reported, or quitting */ }
        writer = null
    }

    private companion object {
        const val TICK_MS = 200L
        const val GATHER_MS = 50L
        const val KEPT_FLAGS = 50
    }
}
