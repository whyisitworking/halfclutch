package dev.cardiag.app

import dev.cardiag.drive.DriveLifecycle
import dev.cardiag.drive.DriveLifecycle.Effect
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.DriveWriter
import dev.cardiag.drive.Gap
import dev.cardiag.drive.Mark
import dev.cardiag.ui.engine.Flag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Owns the drive being recorded: when it starts and ends, and everything written to storage. It has
 * one thread and takes all its work, in order, from one queue, so nothing here needs a lock.
 * It does nothing until [start].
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
        class Plugged(override val tMs: Long, val version: Int) : Job
        class Unplugged(override val tMs: Long) : Job
        class Record(override val tMs: Long) : Job
        class Stop(override val tMs: Long) : Job
        class MarkNow(override val tMs: Long) : Job
        class Motion(override val tMs: Long, val values: String) : Job
        class Lost(override val tMs: Long, val fromMs: Long) : Job
        class DroppedByBoard(override val tMs: Long) : Job
        class Settle(override val tMs: Long, val done: CountDownLatch) : Job
        class Quit(override val tMs: Long) : Job
    }

    private val jobs = ArrayBlockingQueue<Job>(QUEUE)
    private val thread = Thread(::work, "clerk")
    private val life = DriveLifecycle()
    private var writer: DriveWriter? = null
    /** When the current drive began; every stored time counts from here. */
    private var zero = 0L
    private var awayFrom = 0L
    private var awayWhy = ""
    private var lastId: String? = null
    private var boardVersion = 0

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
    fun mark() = jobs.put(Job.MarkNow(now()))
    fun plugged(version: Int) = jobs.put(Job.Plugged(now(), version))
    fun unplugged() = jobs.put(Job.Unplugged(now()))
    fun boardDroppedFrames() { if (wantsFrames) jobs.put(Job.DroppedByBoard(now())) }

    /** One row of motion readings, without its time. Given up at once if storage is behind. */
    fun motion(values: String) { if (wantsFrames) jobs.offer(Job.Motion(now(), values)) }

    /** Waits a while for storage before giving the message up. Returns false if it was lost. */
    fun frame(tMs: Long, line: ByteArray): Boolean = jobs.offer(Job.Frame(tMs, line), PATIENCE_MS, TimeUnit.MILLISECONDS)

    fun lost(fromMs: Long, toMs: Long): Boolean = jobs.offer(Job.Lost(toMs, fromMs))

    fun clearFlags() { flags = emptyList() }

    /** Waits until everything asked so far is done. */
    fun settle() {
        val done = CountDownLatch(1)
        jobs.put(Job.Settle(now(), done))
        done.await()
    }

    /** Saves what is being recorded and ends the thread. */
    fun quit() {
        jobs.put(Job.Quit(now()))
        thread.join()
    }

    // ---- everything below runs on the clerk's own thread

    private fun work() {
        store.recover()
        while (true) {
            // asleep unless something happens, except during a drive
            val job = if (life.state == DriveLifecycle.State.Idle) jobs.take() else jobs.poll(TICK_MS, TimeUnit.MILLISECONDS)
            if (job is Job.Quit) break
            val t = job?.tMs ?: now()
            try {
                if (job != null) handle(job, t)
                act(life.tick(t), t)
                writer?.let { keep(it, t) }
            } catch (_: IOException) {
                giveUp()
            }
            if (job is Job.Settle) job.done.countDown()
        }
        closeQuietly()
    }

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
            is Job.Plugged -> { boardVersion = job.version; act(life.plugged(t), t) }
            is Job.Unplugged -> act(life.unplugged(t), t)
            is Job.Record -> if (state.value.link == Link.LISTENING || state.value.link == Link.SILENT) act(life.record(t), t)
            is Job.Stop -> act(life.stop(t), t)
            is Job.MarkNow -> writer?.let {
                it.mark(Mark(t - zero, by = "you", kind = "button"))
                flags = flags.takeLast(KEPT_FLAGS) + Flag(t, "Felt off", byYou = true)
            }
            is Job.Motion -> writer?.motion("${t - zero},${job.values}")
            is Job.Lost -> writer?.gap(Gap(job.fromMs - zero, t - zero, "lost"))
            is Job.DroppedByBoard -> writer?.boardDroppedFrames()
            is Job.Settle, is Job.Quit -> Unit
        }
    }

    private fun act(effect: Effect?, t: Long) {
        when (effect) {
            Effect.START -> {
                zero = t
                writer = store.create(wallClock(), boardVersion, state.value.demo).also { lastId = it.id }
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
                awayFrom = t
                awayWhy = "stopped"
                wantsFrames = false
                writer?.close()
                writer = null
                state.update { it.copy(recording = false, paused = false, savedMs = t - zero, storageLow = false) }
            }
            null -> Unit
        }
    }

    private fun showRecording() {
        wantsFrames = true
        state.update { it.copy(recording = true, paused = false, sinceMs = zero, savedMs = null, storageFailed = false) }
    }

    /** Storage refused: end the drive and say so. */
    private fun giveUp() {
        wantsFrames = false
        life.abandon()
        closeQuietly()
        state.update { it.copy(recording = false, paused = false, storageLow = false, storageFailed = true) }
    }

    private fun closeQuietly() {
        try { writer?.close() } catch (_: IOException) { /* already being reported, or quitting */ }
        writer = null
    }

    private companion object {
        const val QUEUE = 20_000
        const val PATIENCE_MS = 2_000L
        const val TICK_MS = 200L
        const val KEPT_FLAGS = 50
    }
}
