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
 * [STANDSTILL_MS], it asks the engine whether it keeps any problems ([EngineQuestions]). It is the lane
 * behind the scan and ahead of a drive's asking ([BoardAsking]): a scan taking the board, the car moving, going quiet or a
 * board fault stops it, and it starts over at a later standstill. Only the car the app knows is asked: it is seen to
 * stand still in its broadcasts, as for a scan. Any other car is asked nothing before its driver has answered a scan's
 * two questions (D46, D49). A cable back within [PATIENCE_MS], as a drive waits for it, is the same plug-in. Everything
 * here runs on the reader thread; [keep] must not wait.
 */
internal class CheckRun(
    private val stats: LiveStats,
    private val names: CodeNames,
    private val now: () -> Long,
    private val wallClock: () -> Long,
    private val board: BoardAsking,
    /** Whether the check is a pretend car's comes with it. */
    private val keep: (EngineCheck, Boolean) -> Unit,
) : BoardAsking.Lane {
    private val mutableState = MutableStateFlow<CheckState>(CheckState.Waiting)
    val state: StateFlow<CheckState> = mutableState.asStateFlow()

    private var session: BoardSession? = null
    /** The asking under way. */
    private var asking: EngineQuestions? = null
    /** How the check of this plug-in ended. */
    private var outcome: CheckState? = null
    /** When a board that asks last went. */
    private var goneAt = 0L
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
        val same = !pretend && !this.pretend && now() - goneAt <= PATIENCE_MS
        this.pretend = pretend
        if (same) return
        outcome = null
        notBefore = Long.MIN_VALUE
        faults = 0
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
        if (outcome != null) showOutcome() else if (stoodStill(t) && t >= notBefore && !s.stopping && board.mayAsk(this)) start()
    }

    /** The outcome is shown once the car is recognised; a cable put back into a car the app does not know shows none. */
    private fun showOutcome() {
        val known = stats.snapshot().known ?: return
        if (!known) outcome = null
        mutableState.value = outcome ?: CheckState.Waiting
    }

    private fun stoodStill(t: Long): Boolean {
        if (stats.snapshot().standsStill != true) stillSince = -1 else if (stillSince < 0) stillSince = t
        return stillSince >= 0 && t - stillSince >= STANDSTILL_MS
    }

    private fun start() {
        val q = EngineQuestions()
        board.open(this, q)
        asking = q
        mutableState.value = CheckState.Checking
    }

    private fun ask(s: BoardSession, q: EngineQuestions) {
        // looked at before every question, so none is sent to a car that moves
        if (stats.snapshot().standsStill != true) return stop()
        if (q.done) return finish(q.verdict(wallClock(), names))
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

    private fun finish(how: CheckState) {
        stop()
        outcome = how
        mutableState.value = how
        if (how is CheckState.Done) keep(how.check, pretend)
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
        /** How long the car must have stood still. */
        const val STANDSTILL_MS = 3_000L
        /** As long as a drive waits for its cable ([dev.cardiag.drive.DriveLifecycle]). */
        const val PATIENCE_MS = 60_000L
        /** After a board fault, or a board that is not ready. */
        const val AGAIN_MS = 60_000L
        const val MOST_FAULTS = 2
    }
}
