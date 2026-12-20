package dev.cardiag.recording

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardPort
import dev.cardiag.board.BoardSession
import dev.cardiag.board.OpenResult
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.LiveStats
import dev.cardiag.live.RecorderStrip
import dev.cardiag.live.Flag
import dev.cardiag.live.LineHistory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import kotlin.concurrent.thread

/**
 * What the screens talk to. It outlives them, reads the board on a thread of its own, keeps the live
 * numbers, and hands everything about the drive to the [DriveClerk]. The reading thread never
 * touches storage.
 */
class Recorder(
    store: DriveStore,
    profile: CarProfile,
    private val now: () -> Long,
    wallClock: () -> Long,
) : LiveSource, BoardUser {
    override val carTitle = profile.title
    override val redLineRpm = profile.redLineRpm
    override val strip = RecorderStrip(profile.ids)
    override val history = LineHistory()
    private val stats = LiveStats(profile, strip, history, now)
    private val mutableState = MutableStateFlow(RecorderState())
    override val state: StateFlow<RecorderState> = mutableState.asStateFlow()
    private val clerk = DriveClerk(store, now, wallClock, mutableState)

    private class Reader {
        @Volatile var session: BoardSession? = null
        /** Another board took its place, or the app let it go: it must no longer change the state. */
        @Volatile var replaced = false
    }

    private var reader: Reader? = null
    /** The newest reading thread, kept even after its board was let go: the next one waits for it to end. */
    private var lastThread: Thread? = null

    init { clerk.start() }

    override fun snapshot(): LiveSnapshot = stats.snapshot(now())

    override fun flags(): List<Flag> {
        val warm = stats.warmAtMs ?: return clerk.flags
        // asked for on every frame, so a new list is made only when something changed
        val kept = withWarmth
        if (kept.atMs == warm && kept.marks === clerk.flags) return kept.all
        return WithWarmth(warm, clerk.flags).also { withWarmth = it }.all
    }

    private class WithWarmth(val atMs: Long, val marks: List<Flag>) { val all = marks + Flag(atMs, "Fully warm", byYou = false) }
    private var withWarmth = WithWarmth(-1, emptyList())

    fun record() = clerk.record()
    fun stop() = clerk.stop()
    /** Marks the moment [atMs], which may be a little while ago. */
    fun mark(atMs: Long = now()) = clerk.mark(atMs)

    /** Keeps what the driver said about the moment marked [atMs]. */
    internal fun words(atMs: Long, samples: ShortArray) = clerk.words(atMs, samples)
    fun motion(values: String) = clerk.motion(values)
    internal val backlog get() = clerk.backlog

    /**
     * Opens a board and starts reading it, all on a new thread. Any earlier board is let go and
     * closed first, so there is never more than one open.
     */
    @Synchronized override fun attach(demo: Boolean, open: () -> BoardPort) {
        val before = lastThread
        reader?.letGo()
        val me = Reader()
        reader = me
        mutableState.update { it.copy(link = Link.CONNECTING, demo = demo) }
        lastThread = thread(name = "board reader", priority = Thread.MAX_PRIORITY) {
            before?.join()
            if (me.replaced) return@thread
            try {
                open().use { port ->
                    val session = BoardSession(port, now)
                    me.session = session
                    if (!me.replaced) read(me, session, demo)
                }
            } catch (_: IOException) {
                show(me, Link.NONE, demo = false)
            }
        }
    }

    /** Lets the board go. A drive being recorded waits for it as if the cable had come out. */
    @Synchronized override fun detach() {
        reader?.letGo()
        reader = null
        mutableState.update { it.copy(link = Link.NONE, demo = false) }
    }

    @Synchronized override fun explain(link: Link) {
        if (reader == null) mutableState.update { it.copy(link = link) }
    }

    private fun Reader.letGo() {
        replaced = true
        session?.stop() // its own thread then closes the port
    }

    private fun show(me: Reader, link: Link, demo: Boolean) {
        if (!me.replaced) mutableState.update { it.copy(link = link, demo = demo) }
    }

    private fun read(me: Reader, session: BoardSession, isDemo: Boolean) {
        val opened = session.open()
        if (opened !is OpenResult.Ready) {
            show(me, when (opened) {
                is OpenResult.TooOld -> Link.TOO_OLD
                OpenResult.NotOurBoard -> Link.NOT_OUR_BOARD
                else -> Link.NONE
            }, demo = false)
            return
        }
        if (me.replaced) return
        if (!clerk.wantsFrames) stats.reset()
        show(me, Link.SILENT, isDemo)
        clerk.plugged(opened.version, isDemo)
        val ear = Ear(me, isDemo)
        session.run(ear, ear::onStatus)
        clerk.unplugged()
        show(me, Link.NONE, demo = false)
    }

    /** Hears every message: counts it, and passes it on while a drive is being recorded. */
    private inner class Ear(private val me: Reader, private val isDemo: Boolean) : BoardListener by stats {
        private var silent = true

        override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
            stats.onFrame(id, data, length, line, lineLength)
            if (silent) { silent = false; show(me, Link.LISTENING, isDemo) }
            if (!clerk.wantsFrames) return
            if (!clerk.frame(now(), line.copyOf(lineLength))) stats.onLost()
        }

        override fun onDamaged() {
            stats.onDamaged()
            clerk.damagedLine()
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

    internal fun shutdown() {
        detach()
        clerk.quit()
    }

    private companion object { const val SILENT_AFTER_MS = 2_000L }
}
