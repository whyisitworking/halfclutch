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
 * The reader's side of the engine check (D63, D64): once per plug-in, when the car has stood still for
 * [EngineQuestions.STANDSTILL_MS], it asks the engine whether it keeps any problems ([EngineQuestions]). It is the lane
 * behind the scan and ahead of a drive's asking ([BoardAsking]): a scan taking the board, the car moving, going quiet or a
 * board fault stops it, and it starts over at a later standstill. A car the app knows is seen to stand still in its
 * broadcasts, as for a scan; any other car's engine is asked for its road speed, and while that is not zero or not told
 * nothing else is asked. A cable back within [PATIENCE_MS], as a drive waits for it, is the same plug-in. Everything
 * here runs on the reader thread; [keep] must not wait.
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
    /** The asking under way. */
    private var asking: EngineQuestions? = null
    /** How the check of this plug-in ended, and whether that car is one the app knows. */
    private var outcome: CheckState? = null
    private var outcomeKnown: Boolean? = null
    /** When a board that asks last went. */
    private var goneAt = 0L
    /** Since when the known car has stood still, or -1. */
    private var stillSince = -1L
    /** Before this, nothing is tried again. */
    private var notBefore = Long.MIN_VALUE
    private var faults = 0
    private var speedsUnread = 0
    private var lookAt = 0L

    fun attached(session: BoardSession) {
        // a board too old to ask, or the sample's
        if (!session.asks) return
        this.session = session
        stillSince = -1
        lookAt = 0
        if (now() - goneAt <= PATIENCE_MS) return
        outcome = null
        notBefore = Long.MIN_VALUE
        faults = 0
        speedsUnread = 0
    }

    /** The board is gone, or let go. */
    fun detached() {
        if (session == null) return
        stop()
        session = null
        goneAt = now()
    }

    override fun wants() = asking != null

    override fun tick() {
        val s = session ?: return
        val q = asking
        if (q != null) return ask(s, q)
        val t = now()
        if (t < lookAt) return
        lookAt = t + LOOK_MS
        if (outcome != null) showOutcome() else if (mayStart(t) && t >= notBefore && !s.stopping && board.mayAsk(this)) start()
    }

    /** The outcome is shown once the car is recognised; a cable put back into another car starts over. */
    private fun showOutcome() {
        val known = stats.snapshot().known ?: return
        if (known != outcomeKnown) {
            outcome = null
            notBefore = Long.MIN_VALUE
        }
        mutableState.value = outcome ?: CheckState.Waiting
    }

    /** Whether the known car has stood still long enough, or another car may be asked for its speed: its own ids are settled. */
    private fun mayStart(t: Long): Boolean {
        val snap = stats.snapshot()
        if (snap.standsStill != true) stillSince = -1 else if (stillSince < 0) stillSince = t
        return when (snap.known) {
            null -> false
            true -> stillSince >= 0 && t - stillSince >= EngineQuestions.STANDSTILL_MS
            false -> stats.broadcastIds() != null && t - stats.lastFrameAt <= QUIET_MS
        }
    }

    private fun start() {
        val q = EngineQuestions(asksSpeed = stats.snapshot().known != true, now)
        board.open(this, q)
        asking = q
        show(q)
    }

    private fun show(q: EngineQuestions) {
        mutableState.value = if (q.parked) CheckState.Checking else CheckState.Waiting
    }

    private fun ask(s: BoardSession, q: EngineQuestions) {
        // looked at before every question, so none is sent to a car that moves
        val still = if (q.asksSpeed) now() - stats.lastFrameAt <= QUIET_MS else stats.snapshot().standsStill == true
        if (!still) return stop()
        when (q.stop) {
            EngineQuestions.Stop.MOVING -> return stop(MOVING_AGAIN_MS)
            EngineQuestions.Stop.SPEED_UNREAD -> return if (++speedsUnread >= MOST_TRIES) stopForGood() else stop(AGAIN_MS)
            null -> Unit
        }
        if (q.done) return finish(q.verdict(wallClock(), names))
        show(q)
        if (s.stopping || !board.ready()) return
        board.asker?.tick()
    }

    /** Back to listening, and to waiting for a standstill, at least [againMs] from now. */
    private fun stop(againMs: Long = 0) {
        if (asking != null) {
            asking = null
            board.close(this)
        }
        notBefore = maxOf(notBefore, now() + againMs)
        stillSince = -1
        mutableState.value = CheckState.Waiting
    }

    /** The engine never tells its speed: it is not asked again in this plug-in. */
    private fun stopForGood() {
        stop()
        notBefore = Long.MAX_VALUE
    }

    private fun finish(how: CheckState) {
        stop()
        outcome = how
        outcomeKnown = stats.snapshot().known
        mutableState.value = how
        if (how is CheckState.Done) keep(how.check)
    }

    override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        if (asking != null) board.asker?.onFrame(id, data, length)
    }

    /** A request could not be put on the bus: tried once more later, and then no more. */
    override fun onStatus(flags: Int) {
        if (flags and BoardSession.TX_FAULT == 0 || asking == null) return
        if (++faults >= MOST_FAULTS) finish(CheckState.NoAnswer) else stop(AGAIN_MS)
    }

    /** A scan took the board: the check starts over at a standstill after it. */
    override fun yielded() = stop()

    override fun notReady() = stop(AGAIN_MS)

    private companion object {
        const val LOOK_MS = 100L
        /** As long as a drive waits for its cable ([dev.cardiag.drive.DriveLifecycle]). */
        const val PATIENCE_MS = 60_000L
        /** No message for this long: the car has gone quiet. */
        const val QUIET_MS = 1_000L
        /** After a board fault, a board that is not ready or a speed not told. */
        const val AGAIN_MS = 60_000L
        /** A car that moves is asked for its speed again after this. */
        const val MOVING_AGAIN_MS = 15_000L
        const val MOST_FAULTS = 2
        const val MOST_TRIES = 3
    }
}
