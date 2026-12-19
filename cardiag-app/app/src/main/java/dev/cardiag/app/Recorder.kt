package dev.cardiag.app

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardPort
import dev.cardiag.board.BoardSession
import dev.cardiag.board.OpenResult
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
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
 * What the screens talk to. It outlives them, reads the board on a thread of its own, keeps the live
 * numbers, and hands everything about the drive to the [DriveClerk]. The reading thread never
 * touches storage, so a slow phone cannot make the board wait without it being noticed.
 */
class Recorder(
    store: DriveStore,
    val profile: CarProfile,
    private val now: () -> Long,
    wallClock: () -> Long,
) {
    val strip = RecorderStrip(profile.ids)
    val history = LineHistory()
    private val stats = LiveStats(profile, strip, history, now)
    private val demo = DemoDrive()
    private val mutableState = MutableStateFlow(RecorderState())
    val state: StateFlow<RecorderState> = mutableState.asStateFlow()
    private val clerk = DriveClerk(store, now, wallClock, mutableState)

    private class Reader(val port: BoardPort, val session: BoardSession) {
        var thread: Thread? = null
        /** Another board took its place, or the app let it go: it must no longer change the state. */
        @Volatile var replaced = false
    }

    private var reader: Reader? = null
    @Volatile private var demoSince = -1L

    init { clerk.start() }

    /** Everything the screen needs for one drawn frame. */
    fun snapshot(): LiveSnapshot = stats.snapshot(now())

    /** The flags on the paper: the user's marks, and what the app noticed by itself. */
    fun flags(): List<Flag> {
        val since = demoSince
        if (since < 0) return clerk.flags
        val lap = (demo.lengthSeconds * 1000).toLong()
        val warm = since + (now() - since) / lap * lap + (DemoDrive.WARM_AT * 1000).toLong()
        return clerk.flags + Flag(warm, "Fully warm", byYou = false)
    }

    fun record() = clerk.record()
    fun stop() = clerk.stop()
    fun mark() = clerk.mark()
    fun motion(values: String) = clerk.motion(values)

    /** Starts reading [port]. Any earlier board is let go first, so there is never more than one reader. */
    @Synchronized fun attach(port: BoardPort, demo: Boolean = false) {
        val before = reader
        before?.letGo()
        val next = Reader(port, BoardSession(port, now))
        reader = next
        next.thread = thread(name = "board reader") {
            before?.thread?.join()
            try { read(next, demo) } finally { port.close() }
        }
    }

    /** Lets the board go. A drive being recorded waits for it as if the cable had come out. */
    @Synchronized fun detach() {
        reader?.letGo()
        reader = null
        mutableState.update { it.copy(link = Link.NONE, demo = false) }
    }

    private fun Reader.letGo() {
        replaced = true
        session.stop() // its own thread then closes the port
    }

    private fun show(me: Reader, link: Link, demo: Boolean) {
        if (!me.replaced) mutableState.update { it.copy(link = link, demo = demo) }
    }

    private fun read(me: Reader, isDemo: Boolean) {
        val opened = me.session.open()
        if (opened !is OpenResult.Ready) {
            show(me, when (opened) {
                is OpenResult.TooOld -> Link.TOO_OLD
                OpenResult.NotOurBoard -> Link.NOT_OUR_BOARD
                else -> Link.NONE
            }, demo = false)
            return
        }
        if (me.replaced) return
        if (!state.value.recording) { stats.reset(); clerk.clearFlags() }
        demoSince = if (isDemo) now() else -1
        stats.playDemo(if (isDemo) demo else null, now())
        show(me, Link.SILENT, isDemo)
        clerk.plugged(opened.version)
        val ear = Ear(me, isDemo)
        me.session.run(ear, ear::onStatus)
        clerk.unplugged()
        show(me, Link.NONE, demo = false)
    }

    /** Hears every message: counts it, and passes it on while a drive is being recorded. */
    private inner class Ear(private val me: Reader, private val isDemo: Boolean) : BoardListener by stats {
        private var silent = true
        private var lostFrom = -1L

        override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
            stats.onFrame(id, data, length, line, lineLength)
            if (silent) { silent = false; show(me, Link.LISTENING, isDemo) }
            if (!clerk.wantsFrames) return
            val t = now()
            if (lostFrom >= 0 && clerk.lost(lostFrom, t)) lostFrom = -1
            if (!clerk.frame(t, line.copyOf(lineLength))) {
                stats.onLost()
                if (lostFrom < 0) lostFrom = t
            }
        }

        fun onStatus(flags: Int) {
            stats.onStatus(flags)
            if (flags and BoardSession.DROPPED != 0) clerk.boardDroppedFrames()
            if (!silent && now() - stats.lastFrameAt > SILENT_AFTER_MS) {
                silent = true
                show(me, Link.SILENT, isDemo)
            }
        }
    }

    /** Waits until everything asked so far is done. */
    internal fun settle() = clerk.settle()

    fun shutdown() {
        detach()
        clerk.quit()
    }

    private companion object { const val SILENT_AFTER_MS = 2_000L }
}
