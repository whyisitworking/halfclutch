package dev.cardiag.recording

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardPort
import dev.cardiag.board.BoardSession
import dev.cardiag.board.LinkEnd
import dev.cardiag.board.OpenResult
import dev.cardiag.car.CarProfile
import dev.cardiag.check.CheckSource
import dev.cardiag.check.CheckState
import dev.cardiag.check.CheckStore
import dev.cardiag.check.CodeNames
import dev.cardiag.check.EngineCheck
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.MovesOff
import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.LiveStats
import dev.cardiag.live.Flag
import dev.cardiag.live.LineHistory
import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.scan.ScanStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import kotlin.concurrent.thread

/**
 * What the screens talk to. It outlives them, reads the board on a thread of its own, keeps the live
 * numbers, and hands everything about the drive to the [DriveClerk]. It also runs a scan of the car: the asking on the
 * reading thread ([ScanRun]), the files on the [ScanClerk]'s. Once a car has been scanned, its drives keep asking for
 * what the scan found ([DriveAsking]). A parked car's engine is asked once whether it keeps any problems ([CheckRun]).
 * The reading thread never touches storage.
 */
class Recorder internal constructor(
    store: DriveStore,
    profile: CarProfile,
    private val now: () -> Long,
    wallClock: () -> Long,
    /** Where scans are kept; without it the car is never scanned, and its drives ask nothing. */
    scans: ScanStore?,
    /** Where the last engine check is kept; without it the engine is not checked. */
    checks: CheckStore? = null,
    /** Makes the scan clerk; tests may stand in their own. */
    scanClerkFor: (ScanStore, ScanStates) -> ScanClerk,
) : LiveSource, BoardUser, ScanSource, CheckSource {
    constructor(
        store: DriveStore, profile: CarProfile, now: () -> Long, wallClock: () -> Long, scans: ScanStore? = null, checks: CheckStore? = null,
    ) : this(store, profile, now, wallClock, scans, checks, { s, state -> ScanClerk(s, now, wallClock, state) })

    override val redLineRpm = profile.redLineRpm
    override val firingOrder = profile.firingOrder
    override val history = LineHistory()
    private val stats = LiveStats(profile, history, now)
    private val mutableState = MutableStateFlow(RecorderState())
    override val state: StateFlow<RecorderState> = mutableState.asStateFlow()
    private val clerk = DriveClerk(store, now, wallClock, mutableState)
    private val scanState = ScanStates()
    override val scan: StateFlow<ScanState> = scanState.flow
    private val scanClerk = scans?.let { scanClerkFor(it, scanState) }
    private val boardAsking = BoardAsking(now)
    private val scanRun = ScanRun(stats, scanClerk, profile.engineRequestId, now, { state.value.link }, clerk::stop, scanState, boardAsking)
    private val checkClerk = checks?.let { CheckClerk(it, now) }
    private val checkRun = checkClerk?.let { CheckRun(stats, CodeNames.load(), now, wallClock, boardAsking, it::keep) }
    override val check: StateFlow<CheckState> = checkRun?.state ?: MutableStateFlow(CheckState.Waiting)
    override val lastCheck: StateFlow<EngineCheck?> = checkClerk?.last ?: MutableStateFlow(null)
    private val driveAsking = DriveAsking(stats, scanClerk, clerk, { state.value.driveId?.takeIf { clerk.wantsFrames } }, boardAsking, now)

    private class Reader {
        @Volatile var session: BoardSession? = null
        /** Another board took its place, or the app let it go: it must no longer change the state. */
        @Volatile var replaced = false
    }

    private val movesOff = MovesOff()
    private var reader: Reader? = null
    /** The newest reading thread, kept even after its board was let go: the next one waits for it to end. */
    private var lastThread: Thread? = null

    init {
        // a scan first: while it runs, nothing else asks, and nothing makes the scan yield the board; then the engine check
        boardAsking.add(scanRun)
        checkRun?.let(boardAsking::add)
        boardAsking.add(driveAsking)
        clerk.start()
        scanClerk?.start()
        checkClerk?.start()
    }

    override fun snapshot(): LiveSnapshot = stats.snapshot()

    /** Hears every real message, whether or not a drive is being recorded; never the sample drive's. */
    @Volatile var coach: CarListener? = null

    /** The ids the car broadcasts, once they are settled, which name it among the scans ([ScanStore.carFor]); null before. */
    fun broadcastIds(): Set<Int>? = stats.broadcastIds()

    /** The moments marked on this drive. */
    override fun flags(): List<Flag> = clerk.flags

    /** Whether a drive is recorded by itself once the car moves off (D71). Turned on in the middle of one, it begins at once. */
    fun autoRecord(on: Boolean) {
        mutableState.update { it.copy(auto = on, unrecordedSinceMs = null, settled = it.settled && !on) }
        if (on) movesOff.again()
    }

    /** Hears the car for itself before the [coach] does: a real one that moves off begins its drive. */
    private val ears = CarListener { tMs, known, moment ->
        if ((known == false) != state.value.strange) mutableState.update { it.copy(strange = known == false) }
        if (moment != null) hear(moment)
        coach?.heard(tMs, known, moment)
    }

    private fun hear(m: CarMoment) {
        decide(m)
        if (movesOff.settled != state.value.settled) mutableState.update { it.copy(settled = movesOff.settled) }
    }

    private fun decide(m: CarMoment) {
        val moves = movesOff.moves(m.tMs, m.rpm, m.kmh)
        val now = state.value
        if (now.unrecordedSinceMs != null && (m.rpm ?: 0f) <= RUNNING_RPM) mutableState.update { it.copy(unrecordedSinceMs = null) }
        if (now.recording) return movesOff.settle()
        // whatever became of the drive before a scan, the one after it is new
        if (scanState.value.running) return movesOff.again()
        if (!moves) return
        movesOff.settle()
        if (now.auto) clerk.record(byItself = true) else mutableState.update { if (it.recording) it else it.copy(unrecordedSinceMs = m.tMs) }
    }

    /** Starts recording a drive; not while a scan runs, which is a session of its own. */
    fun record() { if (!scanState.value.running) clerk.record() }
    fun stop() = clerk.stop()
    /** Marks the moment [atMs], which may be a little while ago. */
    fun mark(atMs: Long = now()) = clerk.mark(atMs)

    /** Keeps what the driver said about the moment marked [atMs]. */
    internal fun words(atMs: Long, samples: ShortArray) = clerk.words(atMs, samples)
    fun motion(values: String) = clerk.motion(values)
    internal val backlog get() = clerk.backlog
    internal val scanBacklog get() = scanClerk?.backlog ?: 0

    /**
     * Scans the car (design §2): a new scan session, or with [scan] the stopped scan of that id goes on, on the same car
     * only (D54); with [longSweep] that scan goes on into its optional long sweep, which needs the engine running. A drive
     * being recorded is saved first. A car the app knows must stand still, and its engine state is read from it; for any
     * other car the user must say [parked] (no means no scan) and [engineRunning], or [ScanState.needsAnswers] stays
     * true. See [ScanState.why].
     */
    fun startScan(parked: Boolean? = null, engineRunning: Boolean? = null, scan: String? = null, longSweep: Boolean = false) =
        scanRun.start(parked, engineRunning, scan, longSweep)

    /** Pauses the scan after the question in flight; the board listens only. Continue goes on with it. */
    fun pauseScan() = scanRun.pause()

    /**
     * Opens a board and starts reading it, all on a new thread. Any earlier board is let go and
     * closed first, so there is never more than one open.
     */
    @Synchronized override fun attach(demo: Boolean, open: () -> BoardPort) {
        val before = lastThread
        reader?.letGo()
        val me = Reader()
        reader = me
        mutableState.update { it.copy(link = Link.CONNECTING, demo = demo, strange = false) }
        lastThread = thread(name = "board reader", priority = Thread.MAX_PRIORITY) {
            before?.join()
            if (me.replaced) return@thread
            try {
                open().use { port ->
                    val session = BoardSession(port, now)
                    me.session = session
                    if (!me.replaced) read(me, session, demo, port.pretend)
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

    private fun read(me: Reader, session: BoardSession, isDemo: Boolean, pretend: Boolean) {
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
        boardAsking.attached(session)
        scanRun.attached(session, opened.version)
        checkRun?.attached(session, pretend)
        driveAsking.attached(session)
        var end = LinkEnd.STOPPED
        try {
            end = session.run(ear, ear::onStatus, boardAsking::tick)
        } finally {
            driveAsking.detached()
            checkRun?.detached()
            scanRun.detached(end)
            boardAsking.detached()
        }
        clerk.unplugged(stats.lastFrameAt, gapWhy(end))
        show(me, Link.NONE, demo = false)
    }

    /** Hears every message: counts it, and passes it on while a drive is being recorded. */
    private inner class Ear(private val me: Reader, private val isDemo: Boolean) : BoardListener by stats {
        private var silent = true

        override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
            stats.onFrame(id, data, length, line, lineLength, if (isDemo) null else ears)
            boardAsking.onFrame(id, data, length, line, lineLength)
            if (silent) { silent = false; show(me, Link.LISTENING, isDemo) }
            if (!clerk.wantsFrames) return
            if (!clerk.frame(now(), line.copyOf(lineLength))) stats.onLost()
        }

        override fun onDamaged() {
            stats.onDamaged()
            clerk.damagedLine()
        }

        /** "z": the board took a request. */
        override fun onReply(text: String) {
            if (text == "z") boardAsking.accepted()
            stats.onReply(text)
        }

        /** A request the board refused is settled by the asker as never sent, and is not an error. */
        override fun onRefused() {
            if (!boardAsking.refused()) stats.onRefused()
        }

        fun onStatus(flags: Int) {
            stats.onStatus(flags)
            boardAsking.onStatus(flags)
            if (flags and BoardSession.DROPPED != 0) clerk.boardDroppedFrames()
            if (!silent && now() - stats.lastFrameAt > SILENT_AFTER_MS) {
                silent = true
                show(me, Link.SILENT, isDemo)
            }
        }
    }

    /** Waits until everything asked so far is done, at most [SETTLE_MS] for each clerk; false if either was not done. */
    internal fun settle(): Boolean {
        val drive = clerk.settle()
        val scan = scanClerk?.settle() ?: true
        val check = checkClerk?.settle() ?: true
        return drive && scan && check
    }

    /** As [settle], for the drive's clerk alone: what the driver said is the drive's. */
    internal fun settleDrive(): Boolean = clerk.settle()

    internal fun shutdown() {
        val reading = synchronized(this) { lastThread }
        detach()
        reading?.join(2_000) // a scan in hand is paused before its clerk stops
        clerk.quit()
        scanClerk?.quit()
        checkClerk?.quit()
    }

    private companion object {
        const val SILENT_AFTER_MS = 2_000L

        /** How a drive's gap names the end of the link ([dev.cardiag.drive.Gap]). */
        fun gapWhy(end: LinkEnd) = when (end) {
            LinkEnd.UNPLUGGED, LinkEnd.STOPPED -> "cable"
            LinkEnd.READ_FAILED -> "read failed"
            LinkEnd.SEND_FAILED -> "send failed"
            LinkEnd.NOT_ANSWERING -> "not answering"
        }
    }
}
