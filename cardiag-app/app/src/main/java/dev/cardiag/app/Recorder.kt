package dev.cardiag.app

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardPort
import dev.cardiag.board.BoardSession
import dev.cardiag.board.OpenResult
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveLifecycle
import dev.cardiag.drive.DriveLifecycle.Effect
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.DriveWriter
import dev.cardiag.drive.Gap
import dev.cardiag.drive.Mark
import dev.cardiag.live.DemoDrive
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.LiveStats
import dev.cardiag.ui.RecorderStrip
import dev.cardiag.ui.engine.Flag
import dev.cardiag.ui.engine.LineHistory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

enum class Link { NONE, NOT_OUR_BOARD, TOO_OLD, SILENT, LISTENING }

data class RecorderState(
    val link: Link = Link.NONE,
    val demo: Boolean = false,
    val recording: Boolean = false,
    /** Recording, but the cable is out and the drive waits for it. */
    val paused: Boolean = false,
    /** When the drive being recorded began, on the same clock as everything else. */
    val sinceMs: Long = 0,
    /** Length of the drive that was just saved. */
    val savedMs: Long? = null,
    /** The phone is nearly full: marks and readings are kept, messages are not. */
    val storageLow: Boolean = false,
    /** The last drive could not be written at all. */
    val storageFailed: Boolean = false,
)

/**
 * Joins the board, the live numbers and the drive on storage. It outlives the screens.
 *
 * Two threads: the reader owns the board and never touches storage; the clerk owns the drive and
 * everything that decides about it, and takes all its work, in order, from one queue.
 */
class Recorder(
    private val store: DriveStore,
    val profile: CarProfile,
    private val now: () -> Long,
    private val wallClock: () -> Long,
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
        class Dropped(override val tMs: Long) : Job
        class Settle(override val tMs: Long, val done: CountDownLatch) : Job
        class Quit(override val tMs: Long) : Job
    }

    val strip = RecorderStrip(profile.ids)
    val history = LineHistory()
    private val stats = LiveStats(profile, strip, history, now)
    private val mutableState = MutableStateFlow(RecorderState())
    val state: StateFlow<RecorderState> = mutableState.asStateFlow()

    private val jobs = ArrayBlockingQueue<Job>(QUEUE)
    /** The clerk wants frames: a drive is being recorded. */
    @Volatile private var wanted = false
    @Volatile private var userFlags = emptyList<Flag>()
    @Volatile private var demoSince = -1L

    private class Reader(val port: BoardPort, val session: BoardSession) { var thread: Thread? = null; @Volatile var replaced = false }
    private var reader: Reader? = null

    private val clerk = thread(name = "clerk") { clerkLoop() }

    /** Everything the screen needs for one drawn frame. */
    fun snapshot(): LiveSnapshot = stats.snapshot(now())

    fun flags(): List<Flag> {
        val since = demoSince
        if (since < 0) return userFlags
        val lap = (demo.lengthSeconds * 1000).toLong()
        val warm = since + (now() - since) / lap * lap + (DemoDrive.WARM_AT * 1000).toLong()
        return userFlags + Flag(warm, "Fully warm", byYou = false)
    }

    private val demo = DemoDrive()

    // ---- board

    /** Starts reading [port]. Any earlier board is let go first, so there is never more than one reader. */
    @Synchronized fun attach(port: BoardPort, demo: Boolean = false) {
        val before = reader
        before?.letGo()
        val next = Reader(port, BoardSession(port, now))
        reader = next
        next.thread = thread(name = "board reader") {
            before?.thread?.join()
            readLoop(next, demo)
        }
    }

    /** Lets the board go. A drive being recorded waits for it as if the cable had come out. */
    @Synchronized fun detach() {
        reader?.letGo()
        reader = null
        if (!wanted) mutableState.update { it.copy(link = Link.NONE, demo = false) }
    }

    private fun Reader.letGo() {
        replaced = true
        session.stop()
        port.close()
    }

    private fun readLoop(me: Reader, isDemo: Boolean) {
        val opened = me.session.open()
        if (me.replaced) return
        if (opened !is OpenResult.Ready) {
            me.port.close()
            val link = when (opened) {
                is OpenResult.TooOld -> Link.TOO_OLD
                OpenResult.NotOurBoard -> Link.NOT_OUR_BOARD
                else -> Link.NONE
            }
            mutableState.update { it.copy(link = link, demo = false) }
            return
        }
        if (!state.value.recording) { stats.reset(); userFlags = emptyList() }
        demoSince = if (isDemo) now() else -1
        stats.playDemo(if (isDemo) demo else null, now())
        mutableState.update { it.copy(link = Link.SILENT, demo = isDemo) }
        jobs.put(Job.Plugged(now(), opened.version))
        var silent = true
        var lostFrom = -1L
        me.session.run(object : BoardListener by stats {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                stats.onFrame(id, data, length, line, lineLength)
                if (silent) { silent = false; mutableState.update { it.copy(link = Link.LISTENING) } }
                if (!wanted) return
                val t = now()
                if (lostFrom >= 0 && jobs.offer(Job.Lost(t, lostFrom))) lostFrom = -1
                // waits for storage before giving a message up; the board buffers meanwhile
                if (!jobs.offer(Job.Frame(t, line.copyOf(lineLength)), STORAGE_PATIENCE_MS, TimeUnit.MILLISECONDS)) {
                    stats.onLost()
                    if (lostFrom < 0) lostFrom = t
                }
            }
        }) { boardFlags ->
            stats.onStatus(boardFlags)
            if (boardFlags and 0x01 != 0 && wanted) jobs.put(Job.Dropped(now()))
            if (!silent && now() - stats.lastFrameAt > SILENT_AFTER_MS) {
                silent = true
                mutableState.update { it.copy(link = Link.SILENT) }
            }
        }
        me.port.close()
        jobs.put(Job.Unplugged(now()))
        if (!me.replaced) mutableState.update { it.copy(link = Link.NONE, demo = false) }
    }

    // ---- the user

    fun record() = jobs.put(Job.Record(now()))
    fun stop() = jobs.put(Job.Stop(now()))
    fun mark() = jobs.put(Job.MarkNow(now()))

    /** One row of motion readings, without its time. */
    fun motion(values: String) { if (wanted) jobs.offer(Job.Motion(now(), values)) }

    /** Waits until everything asked so far is done. */
    internal fun settle() {
        val done = CountDownLatch(1)
        jobs.put(Job.Settle(now(), done))
        done.await()
    }

    fun shutdown() {
        detach()
        jobs.put(Job.Quit(now()))
        clerk.join()
    }

    // ---- the clerk: owns everything below

    private val life = DriveLifecycle()
    private var writer: DriveWriter? = null
    private var zero = 0L
    private var awayFrom = 0L
    private var awayWhy = ""
    private var lastId: String? = null
    private var boardVersion = 0

    private fun clerkLoop() {
        store.recover()
        while (true) {
            // asleep unless something happens, except during a drive
            val job = if (life.state == DriveLifecycle.State.Idle) jobs.take() else jobs.poll(200, TimeUnit.MILLISECONDS)
            val t = job?.tMs ?: now()
            if (job is Job.Quit) break
            try {
                if (job != null) handle(job, t)
                act(life.tick(t), t)
                writer?.let {
                    it.tick(t - zero)
                    if (it.storageLow != state.value.storageLow) mutableState.update { s -> s.copy(storageLow = it.storageLow) }
                }
            } catch (_: IOException) {
                storageFailed()
            }
            if (job is Job.Settle) job.done.countDown()
        }
        try { writer?.close() } catch (_: IOException) { }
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
                userFlags = userFlags.takeLast(KEPT_FLAGS) + Flag(t, "Felt off", byYou = true)
            }
            is Job.Motion -> writer?.motion("${t - zero},${job.values}")
            is Job.Lost -> writer?.gap(Gap(job.fromMs - zero, t - zero, "lost"))
            is Job.Dropped -> writer?.boardDroppedFrames()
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
                val open = writer ?: store.reopen(lastId!!).also { writer = it }
                open.gap(Gap(awayFrom - zero, t - zero, awayWhy))
                showRecording()
            }
            Effect.PAUSE -> {
                awayFrom = t
                awayWhy = "cable"
                mutableState.update { it.copy(paused = true) }
            }
            Effect.END -> {
                awayFrom = t
                awayWhy = "stopped"
                wanted = false
                writer?.close()
                writer = null
                mutableState.update { it.copy(recording = false, paused = false, savedMs = t - zero, storageLow = false) }
            }
            null -> Unit
        }
    }

    private fun showRecording() {
        wanted = true
        mutableState.update { it.copy(recording = true, paused = false, sinceMs = zero, savedMs = null, storageFailed = false) }
    }

    private fun storageFailed() {
        wanted = false
        life.abandon()
        try { writer?.close() } catch (_: IOException) { }
        writer = null
        mutableState.update { it.copy(recording = false, paused = false, storageFailed = true) }
    }

    private companion object {
        const val QUEUE = 20_000
        const val STORAGE_PATIENCE_MS = 2_000L
        const val SILENT_AFTER_MS = 2_000L
        const val KEPT_FLAGS = 50
    }
}
