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
import dev.cardiag.words.wav
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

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
    /** Each is done at the time it was asked; a message's time is its own. */
    private sealed interface Job {
        class Frame(val line: ByteArray) : Job
        class Plugged(val version: Int, val source: Source) : Job
        class Unplugged(val heardMs: Long, val why: String) : Job
        class Record(val byItself: Boolean) : Job
        data object Stop : Job
        class MarkNow(val atMs: Long) : Job
        class Words(val atMs: Long, val samples: ShortArray) : Job
        class Motion(val values: String) : Job
        class Lost(val fromMs: Long) : Job
        data object DroppedByBoard : Job
        data object Damaged : Job
        class Asking(val driveId: String, val summary: AskingSummary) : Job
    }

    private val clerk = ClerkThread("clerk", "a drive's job", now, object : ClerkThread.Work<Job> {
        override fun starting() {
            // finding them is quick and must come before any new drive; repairing a long one is slow
            val unfinished = store.unfinished()
            if (unfinished.isNotEmpty()) thread(name = "repair") {
                unfinished.forEach { store.repair(it) }
                drivesChanged()
            }
        }

        // asleep unless something happens, except during a drive
        override fun awake() = life.state != DriveLifecycle.State.Idle

        override fun step(job: Job?, tMs: Long) {
            if (job != null) handle(job, tMs)
            act(life.tick(tMs), tMs)
            writer?.let { keep(it, tMs) }
        }

        override fun storageRefused() = giveUp(fault = false)
        override fun faulted() = giveUp(fault = true)
        override fun ending() = closeQuietly()
    }, restMs = GATHER_MS, tickMs = TICK_MS)

    /** When messages began to be given up, or -1. */
    private val lostFrom = AtomicLong(-1)
    private val life = DriveLifecycle()
    private var writer: DriveWriter? = null
    /** When the current drive began; every stored time counts from here. */
    private var zero = 0L
    private var awayFrom = 0L
    /** When the drive began, or last carried on. */
    private var recordingFrom = 0L
    private var awayWhy = ""
    private var lastId: String? = null
    private var boardVersion = 0
    /** The last to ask for a drive was the car moving off. */
    private var byItself = false
    /** Where messages come from now; null while there is no board. */
    private var source: Source? = null

    /** A drive is being recorded, so messages are wanted. */
    @Volatile var wantsFrames = false
        private set

    /** The user's marks, for the paper. */
    @Volatile var flags = emptyList<Flag>()
        private set

    fun start() = clerk.start()

    // ---- asked from other threads

    fun record(byItself: Boolean = false) = clerk.put(Job.Record(byItself))
    fun stop() = clerk.put(Job.Stop)
    fun mark(atMs: Long = now()) = clerk.put(Job.MarkNow(atMs))
    fun words(atMs: Long, samples: ShortArray) = clerk.put(Job.Words(atMs, samples))
    fun plugged(version: Int, demo: Boolean) = clerk.put(Job.Plugged(version, if (demo) Source.DEMO else Source.BOARD))

    /** The link ended, and [why]; the last message was heard at [heardMs]. */
    fun unplugged(heardMs: Long = now(), why: String = "cable") = clerk.put(Job.Unplugged(heardMs, why))

    fun damagedLine() { if (wantsFrames) clerk.put(Job.Damaged) }
    fun boardDroppedFrames() { if (wantsFrames) clerk.put(Job.DroppedByBoard) }

    /** How the asking of drive [driveId] stands; the newest is kept in its notes. Given up once that drive has ended. */
    fun asking(driveId: String, summary: AskingSummary) = clerk.put(Job.Asking(driveId, summary))

    /** One row of motion readings, without its time. */
    fun motion(values: String) { if (wantsFrames && !clerk.full) clerk.put(Job.Motion(values)) }

    val backlog: Int get() = clerk.backlog

    /** One message, which the clerk keeps. Returns false if storage is too far behind and it was lost. */
    fun frame(tMs: Long, line: ByteArray): Boolean {
        if (clerk.full) {
            lostFrom.compareAndSet(-1, tMs)
            return false
        }
        val from = lostFrom.getAndSet(-1)
        if (from >= 0) clerk.put(Job.Lost(from), tMs)
        clerk.putFrame(Job.Frame(line), tMs)
        return true
    }

    /** Waits until everything asked so far is done, at most [timeoutMs]; false if it was not done by then. */
    fun settle(timeoutMs: Long = SETTLE_MS): Boolean = clerk.settle(timeoutMs)

    /** Saves what is being recorded and ends the thread. */
    fun quit() = clerk.quit()

    // ---- everything below runs on the clerk's own thread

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
            is Job.Unplugged -> {
                source = null
                // the link was dead before the phone knew; a longer quiet may be the car's own
                val from = if (t - job.heardMs <= UNNOTICED_MS) maxOf(recordingFrom, minOf(job.heardMs, t)) else t
                act(life.unplugged(from), from)
                if (life.state is DriveLifecycle.State.Paused) awayWhy = job.why
            }
            is Job.Record -> source?.let {
                byItself = job.byItself
                act(life.record(it, t, anew = job.byItself), t)
            }
            Job.Stop -> act(life.stop(t), t)
            is Job.MarkNow -> writer?.let {
                it.mark(Mark(sinceStart(job.atMs), by = "you", kind = "button"))
                flags = flags.takeLast(KEPT_FLAGS) + Flag(job.atMs)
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
            Job.DroppedByBoard -> writer?.boardDroppedFrames()
            Job.Damaged -> writer?.damaged()
            is Job.Asking -> writer?.takeIf { it.id == job.driveId }?.asking(job.summary)
        }
    }

    private fun act(effect: Effect?, t: Long) {
        when (effect) {
            Effect.START -> {
                zero = t
                recordingFrom = t
                lostFrom.set(-1)
                writer = store.create(wallClock(), boardVersion, demo = source == Source.DEMO).also { lastId = it.id }
                state.update { it.copy(marks = 0, words = 0, wordsLost = 0) }
                showRecording()
            }
            Effect.CONTINUE -> {
                val drive = writer ?: store.reopen(checkNotNull(lastId)).also { writer = it }
                drive.gap(Gap(awayFrom - zero, t - zero, awayWhy))
                recordingFrom = t
                showRecording()
            }
            Effect.PAUSE -> {
                awayFrom = t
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
        state.update { it.copy(recording = true, demoDrive = source == Source.DEMO, driveId = lastId, paused = false, sinceMs = zero, byItself = byItself, unrecordedSinceMs = null, savedMs = null, storageFailed = false, appFault = false) }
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
        /** During a drive messages come a thousand times a second. Resting a moment takes them in handfuls instead of waking for each. */
        const val GATHER_MS = 50L
        const val TICK_MS = 200L
        const val KEPT_FLAGS = 50
        /** The longest a dead link goes unnoticed: four status checks a second apart, and some room. */
        const val UNNOTICED_MS = 5_000L
    }
}
