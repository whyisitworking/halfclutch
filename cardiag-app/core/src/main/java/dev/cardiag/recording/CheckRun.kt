package dev.cardiag.recording

import dev.cardiag.board.BoardSession
import dev.cardiag.check.CheckState
import dev.cardiag.check.CodeNames
import dev.cardiag.check.EngineCheck
import dev.cardiag.check.EngineQuestions
import dev.cardiag.live.LiveStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The reader's side of the engine check (D63, D64): once per plug-in, when the car's ids are settled and it has stood
 * still for [STANDSTILL_MS], it asks the engine whether it keeps any problems ([EngineQuestions]). It is the lane behind
 * the scan and ahead of a drive's asking ([BoardAsking]): a scan taking the board, the car moving or going quiet, or a
 * board fault stops it, and it goes on where it was at a later standstill, in at most [MOST_GOES] goes; then what was
 * found is told. Only the car the app knows is asked: it is seen to stand still in its broadcasts, as for a scan. Any
 * other car is asked nothing before its driver has answered a scan's two questions (D46, D49).
 *
 * The phone powers the board, so the cable can leave the car with no unplug seen: a car not heard for over [PATIENCE_MS],
 * as long as a drive waits for it, for whatever reason, is a new plug-in, and nothing is said of a car not heard now.
 * Everything here runs on the reader thread; [keep] must not wait.
 */
internal class CheckRun(
    private val stats: LiveStats,
    private val names: CodeNames,
    private val now: () -> Long,
    private val wallClock: () -> Long,
    private val board: BoardAsking,
    private val keep: (EngineCheck) -> Unit,
) : BoardAsking.Lane {
    private val mutableState = MutableStateFlow<CheckState>(CheckState.Waiting)
    val state: StateFlow<CheckState> = mutableState.asStateFlow()

    private var session: BoardSession? = null
    /** The questions of this plug-in, with the answers so far; null before the first go. */
    private var questions: EngineQuestions? = null
    /** A go is under way: the board is this lane's. */
    private var asking = false
    /** Goes that were stopped after something was sent. */
    private var goes = 0
    private var sendsBefore = 0
    /** How the check of this plug-in ended. */
    private var outcome: CheckState? = null
    /** When the car was last heard. */
    private var heardAt = 0L
    /** Since when the known car has stood still, or -1. */
    private var stillSince = -1L
    /** Before this, nothing is tried again. */
    private var notBefore = Long.MIN_VALUE
    private var faults = 0
    private var pretend = false
    private var lookAt = 0L

    fun attached(session: BoardSession, pretend: Boolean) {
        // a board too old to ask, or the sample's
        if (!session.asks) return
        this.session = session
        stillSince = -1
        lookAt = 0
        // a pretend car is a new one every time, and so is the car after it
        if (pretend || this.pretend) forget()
        this.pretend = pretend
    }

    /** The board is gone, or let go. */
    fun detached() {
        if (session == null) return
        if (asking) stop()
        mutableState.value = CheckState.Waiting
        session = null
    }

    /** A new plug-in: nothing is known of its car. */
    private fun forget() {
        questions = null
        outcome = null
        goes = 0
        faults = 0
        notBefore = Long.MIN_VALUE
    }

    override fun wants() = asking

    override fun tick() {
        val s = session ?: return
        if (asking) return ask(s)
        val t = now()
        if (t < lookAt) return
        lookAt = t + LOOK_MS
        val known = hears(t)
        if (!known) stillSince = -1
        mutableState.value = outcome?.takeIf { known } ?: CheckState.Waiting
        if (known && outcome == null && stats.broadcastIds() != null && stoodStill(t) && t >= notBefore && !s.stopping) start()
    }

    /** Whether the car the app knows is heard now; one heard again too late, or another car, starts over. */
    private fun hears(t: Long): Boolean {
        if (t - stats.lastFrameAt > SILENT_MS) return false
        if (t - heardAt > PATIENCE_MS) forget()
        heardAt = stats.lastFrameAt
        val known = stats.snapshot().known
        if (known == false && stats.broadcastIds() != null) forget()
        return known == true
    }

    private fun stoodStill(t: Long): Boolean {
        if (stats.snapshot().standsStill != true) stillSince = -1 else if (stillSince < 0) stillSince = t
        return stillSince >= 0 && t - stillSince >= STANDSTILL_MS
    }

    private fun start() {
        val q = questions ?: EngineQuestions().also { questions = it }
        if (!board.open(this, q)) return
        asking = true
        sendsBefore = sends()
        mutableState.value = CheckState.Checking
    }

    private fun sends() = board.asker?.sends ?: 0

    private fun ask(s: BoardSession) {
        heardAt = stats.lastFrameAt
        if (questions?.done == true) return finish()
        // looked at before every question, so none is sent to a car that moves
        if (stats.snapshot().standsStill != true) return stop()
        if (s.stopping || !board.ready()) return
        board.asker?.tick()
    }

    /** Ends this go: back to listening, and to waiting for a standstill, at least [againMs] from now, unless it was the last. */
    private fun stop(againMs: Long = 0) {
        if (sends() != sendsBefore) goes++
        if (goes >= MOST_GOES || faults >= MOST_FAULTS) return finish()
        listen()
        notBefore = now() + againMs
        mutableState.value = CheckState.Waiting
    }

    private fun listen() {
        asking = false
        board.close(this)
        stillSince = -1
    }

    /** Every question has its answer, or no more will be asked: tells what the answers come to. */
    private fun finish() {
        listen()
        val how = checkNotNull(questions).verdict(wallClock(), names)
        outcome = how
        mutableState.value = how
        // a pretend car's is only looked at
        if (how is CheckState.Done && !pretend) keep(how.check)
    }

    override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        if (asking) board.asker?.onFrame(id, data, length)
    }

    /** A request could not be put on the bus: tried once more later, and then no more. */
    override fun onStatus(flags: Int) {
        if (flags and BoardSession.TX_FAULT == 0 || !asking) return
        faults++
        stop(AGAIN_MS)
    }

    /** A scan took the board: the check goes on at a standstill after it. */
    override fun yielded() = stop()

    override fun notReady() = stop(AGAIN_MS)

    private companion object {
        const val LOOK_MS = 100L
        /** How long the car must have stood still. */
        const val STANDSTILL_MS = 3_000L
        /** As long as a drive waits for its cable ([dev.cardiag.drive.DriveLifecycle]). */
        const val PATIENCE_MS = 60_000L
        /** After a board fault, or a board that is not ready. */
        const val AGAIN_MS = 60_000L
        const val MOST_FAULTS = 2
        const val MOST_GOES = 3
        /** No message for this long: the car is silent, as the live screen has it. */
        const val SILENT_MS = 2_000L
    }
}
