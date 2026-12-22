package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Asker
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Questions
import dev.cardiag.asking.Request
import dev.cardiag.asking.ScanPlan
import dev.cardiag.asking.VinMask
import dev.cardiag.board.BoardSession
import dev.cardiag.board.LinkEnd
import dev.cardiag.car.CarCheck
import dev.cardiag.live.LiveStats
import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.scan.CheckFail
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The reader's side of a scan (design §2, D54): runs the plan through an [Asker] on the board reader thread, checks the
 * first request did no harm, and pauses whenever the car moves, the bus goes quiet, the board faults, the link drops
 * (saying how) or the user asks. Before a stopped scan goes on, the car is asked its VIN to make sure it is the same car;
 * the long sweep needs the engine running. Every pause sends `L`, so the board only listens again. Storage is the
 * [ScanClerk]'s alone; this side only hands it frames and answers. [start] and [pause] may be called from any thread and
 * reach the reader through a queue; everything else runs on the reader thread, which owns [Asker] and the plan, and never waits.
 */
internal class ScanRun(
    private val stats: LiveStats,
    private val clerk: ScanClerk?,
    /** The engine computer's request id, for the car the app knows. */
    private val engineId: Int?,
    private val now: () -> Long,
    private val link: () -> Link,
    private val stopDrive: () -> Unit,
    private val state: MutableStateFlow<ScanState>,
) {
    private sealed interface Command {
        class Begin(val ready: ScanClerk.Ready) : Command
        /** [start]: the start it was pressed for ([starts] then). */
        class Pause(val why: PauseWhy, val start: Int) : Command
    }

    /** Guards [attached] against the clerk handing over a scan as the board goes. */
    private val lock = Any()
    private var attached = false
    private val commands = ConcurrentLinkedQueue<Command>()
    @Volatile private var session: BoardSession? = null
    @Volatile private var boardVersion = 0
    /** The scan being started is of the car the app knows, so it pauses when that car moves or its speed is not heard. */
    @Volatile private var startedKnown = false
    /** A refused "parked?" is shown until the next press. */
    @Volatile private var parkRefused = false
    /** Counts the starts handed to the clerk; a Pause held for a start that never began belongs to an older one. */
    @Volatile private var starts = 0

    // ---- the reader thread only
    /** The one asker of the board, shared with a drive's asking ([DriveAsking]); the two never ask at once. */
    var asker: Asker? = null
        private set
    private var active: Active? = null
    private var checkAt = 0L
    /**
     * A pause pressed while the clerk was still getting the scan ready, with the start it was pressed for ([starts]).
     * The clerk may give that start up without a Begin (another car, a scan being shared, storage): a later start
     * then ignores it.
     */
    private var pauseOnBegin: PauseWhy? = null
    private var pauseFor = 0
    /** When the scan last paused because the car went quiet. */
    private var silentAt = Long.MIN_VALUE / 2

    init {
        clerk?.toReader = { ready -> hand(Command.Begin(ready)) }
        // the clerk's pause belongs to the start it was working on, not to one pressed since
        clerk?.pauseReader = { why, start -> hand(Command.Pause(why, start)) }
    }

    private fun hand(command: Command): Boolean = synchronized(lock) {
        if (attached) commands.add(command)
        attached
    }

    // ---- any thread

    /**
     * See [Recorder.startScan]: a new scan, or with [scan] the stopped scan of that id goes on; with [longSweep] the scan
     * of that id goes on into its optional long sweep, which needs the engine running.
     */
    fun start(parked: Boolean?, engineRunning: Boolean?, scan: String? = null, longSweep: Boolean = false) {
        val clerk = clerk ?: return
        synchronized(lock) {
            if (state.value.running) return
            refusal()?.let { why -> state.update { it.copy(canStart = false, why = why) }; return }
            val ids = stats.broadcastIds() ?: return
            val snap = stats.snapshot()
            val known = snap.known == true
            val engine = if (known) {
                if ((snap.engine ?: 0f) < RUNNING_RPM) ScanEngine.OFF else ScanEngine.RUNNING
            } else {
                if (parked == null || engineRunning == null) { state.update { it.copy(needsAnswers = true) }; return }
                if (!parked) { parkRefused = true; state.update { it.copy(why = ScanRefusal.NOT_PARKED) }; return }
                if (engineRunning) ScanEngine.RUNNING else ScanEngine.OFF
            }
            if (longSweep && engine != ScanEngine.RUNNING) { state.update { it.copy(why = ScanRefusal.ENGINE_OFF) }; return }
            parkRefused = false
            startedKnown = known
            stopDrive()
            starts++
            // The progress shown, and [ScanState.open] (a scan just paused may still be closing), stay until the clerk has
            // the scan ready, so a refused Continue still says where it was. What the press settled goes: the questions
            // asked first of a car the app does not know, and a refusal.
            // copy() keeps every ScanState field as it was: a new field stays on the scan unless it is reset here
            state.update {
                it.copy(
                    running = true, engine = engine, canStart = false, why = null, needsAnswers = false, longSweep = longSweep,
                    secondsLeft = null,
                    // a new scan shows nothing of the last one
                    id = if (scan == null) null else it.id, progress = if (scan == null) null else it.progress,
                    firstCheck = if (scan == null) null else it.firstCheck, asked = if (scan == null) 0 else it.asked,
                    answers = if (scan == null) 0 else it.answers, modules = if (scan == null) 0 else it.modules,
                )
            }
            clerk.begin(
                ScanClerk.Start(
                    ids, engine, if (known) snap.engine else null, if (known) snap.coolant else null, boardVersion,
                    if (known) engineId else null, scan, longSweep, starts,
                ),
            )
        }
    }

    /** See [Recorder.pauseScan]. */
    fun pause() { hand(Command.Pause(PauseWhy.USER, starts)) }

    /** Why a scan cannot be started now, or null. */
    private fun refusal(): ScanRefusal? {
        val s = session ?: return ScanRefusal.NO_BOARD
        if (!s.asks) return ScanRefusal.BOARD_TOO_OLD
        if (clerk == null) return ScanRefusal.NOWHERE_TO_KEEP
        if (link() != Link.LISTENING) return if (link() == Link.SILENT) ScanRefusal.CAR_SILENT else ScanRefusal.NO_BOARD
        if (stats.broadcastIds() == null) return ScanRefusal.LISTENING
        val snap = stats.snapshot()
        if (snap.known == true) {
            val speed = snap.speed ?: return ScanRefusal.READING_SPEED
            if (speed > 0f) return ScanRefusal.MOVING
        }
        return null
    }

    // ---- the reader thread

    fun attached(session: BoardSession, version: Int) {
        synchronized(lock) {
            commands.clear()
            this.session = session
            boardVersion = version
            attached = true
        }
        asker = Asker(session::send, now)
        active = null
        checkAt = 0L
        pauseOnBegin = null
    }

    /**
     * The board is gone, or let go ([end] says how, D54): a scan in hand pauses, saying so. A board that stops altogether
     * also stops the car's messages, so the scan may have paused as silent a moment before the link was given up: that
     * pause takes the link's reason instead.
     */
    fun detached(end: LinkEnd = LinkEnd.STOPPED) {
        val why = pauseFor(end)
        val left = synchronized(lock) {
            attached = false
            buildList { while (true) add(commands.poll() ?: break) }
        }
        if (active != null) pause(why)
        else if (end != LinkEnd.STOPPED && state.value.status == ScanStatus.Paused(PauseWhy.SILENT) && now() - silentAt <= RECLASSIFY_MS) {
            state.value.id?.let { id -> clerk?.repause(id, why) }
            state.update { it.copy(status = ScanStatus.Paused(why)) }
        }
        for (c in left) if (c is Command.Begin) paused(why, c.ready.plan, c.ready.id)
        asker = null
        session = null
        state.update { it.copy(canStart = false, why = ScanRefusal.NO_BOARD, needsAnswers = false) }
    }

    fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        val k = asker ?: return
        k.heard(id, data, length)
        val a = active ?: return
        k.onFrame(id, data, length)
        if (a.holdUntil >= 0 && CarCheck.isBroadcast(id)) a.windowFrames++
        clerk?.frame(now(), line.copyOf(lineLength))
    }

    fun onStatus(flags: Int) {
        if (flags and BoardSession.TX_FAULT == 0) return
        val a = active ?: return
        when {
            a.holdUntil >= 0 -> a.windowFault = true
            a.plan.phase == ScanPlan.Phase.FIRST_CHECK -> a.ending = FirstCheck.Failed(CheckFail.BOARD_FAULT)
            else -> pause(PauseWhy.BOARD_FAULT)
        }
    }

    fun tick() {
        while (true) when (val c = commands.poll() ?: break) {
            is Command.Begin -> begin(c.ready)
            is Command.Pause -> {
                val a = active
                if (a == null) { if (state.value.running) { pauseOnBegin = c.why; pauseFor = c.start } }
                else if (c.why == PauseWhy.USER) a.draining = true
                else pause(c.why)
            }
        }
        val t = now()
        val a = active
        if (a == null) {
            if (t >= checkAt) { checkAt = t + CHECK_MS; showAvailability() }
            return
        }
        a.ending?.let { finish(it); return }
        a.stopping?.let { pause(it); return }
        if (a.holdUntil in 0..t) verdict(a)
        if (active !== a) return
        if (t >= checkAt) {
            checkAt = t + CHECK_MS
            val snap = stats.snapshot()
            if (a.knownCar) {
                // a car known at the start must keep showing that it stands still
                val speed = if (snap.known == true) snap.speed else null
                // unknown while the rest of the bus talks; a bus gone quiet is "silent" (or, in the first check's window, its verdict)
                if (speed == null) {
                    if (a.holdUntil < 0 && t - stats.lastFrameAt < BUS_ALIVE_MS) { pause(PauseWhy.SPEED_UNKNOWN); return }
                }
                else if (speed > 0f) { pause(PauseWhy.MOVING); return }
                // the long sweep needs the engine running (D54)
                if (a.plan.phase == ScanPlan.Phase.LONG_SWEEP && snap.known == true && (snap.engine ?: 0f) < RUNNING_RPM) {
                    pause(PauseWhy.ENGINE_STOPPED); return
                }
            }
            // during the first check's window a quiet bus is the check's own verdict
            if (a.holdUntil < 0 && t - stats.lastFrameAt > SILENT_AFTER_MS) { pause(PauseWhy.SILENT); return }
        }
        val k = asker ?: return
        // let go of, or going: nothing more is sent; detached() pauses the scan
        val s = session ?: return
        if (s.stopping) return
        // until the board takes `O` (it may refuse it just after it is plugged in, and is asked again), nothing is sent
        if (!s.readyToAsk()) {
            if (s.waitingToAskMs() >= NOT_READY_MS) pause(PauseWhy.BOARD_NOT_READY)
            return
        }
        k.tick()
        if (active !== a) return
        a.ending?.let { finish(it); return }
        a.stopping?.let { pause(it); return }
        if (k.busy) return
        if (a.draining) pause(PauseWhy.USER)
        else if (a.plan.phase == ScanPlan.Phase.DONE && a.holdUntil < 0 && a.vin == null) finish(null)
    }

    private fun begin(ready: ScanClerk.Ready) {
        val s = session
        val k = asker
        // a pause pressed for an earlier start that the clerk gave up is stale: the clerk hands over starts in order
        val why = pauseOnBegin?.takeIf { pauseFor == starts }
        pauseOnBegin = null
        if (s == null || k == null || !s.asks || why != null) {
            paused(why ?: PauseWhy.BOARD_CANNOT_ASK, ready.plan, ready.id)
            return
        }
        // reply ids this scan heard before, on a board that may not have heard them yet: never asked
        ready.heard.forEach(k::heard)
        val a = Active(ready.plan, ready.answers, startedKnown, ready.vin, ready.vinAsk)
        active = a
        s.startAsking()
        k.questions = a
        state.update {
            it.copy(
                running = true, status = ScanStatus.Running, firstCheck = ready.firstCheck, engine = ready.engine, why = null,
                canStart = false, id = ready.id, verifying = a.vin != null,
            )
        }
        a.show()
    }

    /** The first check had its answer; 2 s later: was there a board fault, and did the car keep talking as before? */
    private fun verdict(a: Active) {
        when (val failed = verdict(a.windowFault, a.baseline, a.windowFrames, WINDOW_MS)) {
            null -> {
                a.holdUntil = -1
                clerk?.firstCheck(FirstCheck.Passed, a.plan.asked, a.plan.modules)
                state.update { it.copy(firstCheck = FirstCheck.Passed) }
                a.show()
            }
            else -> finish(failed)
        }
    }

    /** Back to listening only: the scan is kept, to be continued. */
    private fun pause(why: PauseWhy) {
        val a = active ?: return
        if (why == PauseWhy.SILENT) silentAt = now()
        quiet()
        paused(why, a.plan, state.value.id)
    }

    /** Tells the clerk, and the screens, that the scan of [plan] paused. */
    private fun paused(why: PauseWhy, plan: ScanPlan, id: String?) {
        clerk?.pause(why, plan.asked, plan.modules)
        state.update { it.copy(running = false, status = ScanStatus.Paused(why), verifying = false, secondsLeft = null, id = id ?: it.id, progress = plan.progress()) }
    }

    /** The scan is over: done, or stopped for good by a failed first check ([firstCheck]). */
    private fun finish(firstCheck: FirstCheck.Failed?) {
        val a = active ?: return
        quiet()
        state.update {
            it.copy(
                running = false, status = ScanStatus.Done, asked = a.plan.asked, total = a.plan.asked, modules = a.plan.modules.size,
                answers = a.answers, firstCheck = firstCheck ?: it.firstCheck, progress = a.plan.progress(), verifying = false, secondsLeft = null,
            )
        }
        clerk?.done(firstCheck, a.plan.asked, a.plan.modules)
    }

    private fun quiet() {
        active = null
        asker?.questions = null
        try {
            session?.stopAsking()
        } catch (_: IOException) {
            // the board is gone; it listens only when it comes back
        }
    }

    private fun showAvailability() {
        if (state.value.running) return
        val why = refusal()
        val snap = stats.snapshot()
        val unknownCar = snap.known == false && stats.broadcastIds() != null
        val engine = if (snap.known == true) snap.engine?.let { if (it < RUNNING_RPM) ScanEngine.OFF else ScanEngine.RUNNING } else null
        state.update {
            if (it.running) it
            else it.copy(
                canStart = why == null, why = why ?: if (parkRefused) ScanRefusal.NOT_PARKED else it.why?.takeIf { w -> w == ScanRefusal.ENGINE_OFF || w == ScanRefusal.OTHER_CAR },
                needsAnswers = why == null && unknownCar, engine = engine ?: if (unknownCar) null else it.engine,
            )
        }
    }

    /**
     * The scan in hand: the plan, and what the asker is given. With [vin], the car is first asked [vinRequest] again (the
     * question that gave the scan its VIN) and the scan goes on only if the VIN is the same (D54); that question is not
     * kept with the scan's answers.
     */
    private inner class Active(val plan: ScanPlan, var answers: Int, val knownCar: Boolean, var vin: ByteArray?, private val vinRequest: Request?) : Questions {
        /** Until when the first check's verdict waits; -1 when it is not waiting. */
        var holdUntil = -1L
        var baseline = 0
        var windowFrames = 0
        var windowFault = false
        /** The user paused: the request in flight is let finish, nothing more is sent. */
        var draining = false
        /** Set when the scan must end; acted on in [tick], not inside the asker. */
        var ending: FirstCheck.Failed? = null
        /** Set when the scan must pause (the VIN check failed); acted on in [tick]. */
        var stopping: PauseWhy? = null
        /** The pace measured so far, ms a question, for the sweep, the modules and the long sweep (D54). */
        private val pace = doubleArrayOf(SWEEP_PACE_MS, READ_PACE_MS, LONG_PACE_MS)
        private var lastAt = -1L

        override val waitMs: Int get() = if (vin != null) VIN_WAIT_MS else plan.waitMs

        override fun next(): Request? {
            if (holdUntil >= 0 || draining || ending != null || stopping != null) return null
            if (vin != null) return vinRequest ?: run { stopping = PauseWhy.VIN_UNREAD; null }
            val first = plan.phase == ScanPlan.Phase.FIRST_CHECK
            val r = plan.next() ?: return null
            if (first) baseline = stats.snapshot().framesPerSecond
            return r
        }

        override fun answered(answer: Answer) {
            val expected = vin
            if (expected != null) {
                val given = VinMask.vinOf(answer)
                when {
                    given == null -> stopping = PauseWhy.VIN_UNREAD
                    !given.contentEquals(expected) -> stopping = PauseWhy.OTHER_CAR
                    else -> { vin = null; state.update { it.copy(verifying = false) }; lastAt = -1 }
                }
                return
            }
            val first = plan.phase == ScanPlan.Phase.FIRST_CHECK
            val phase = plan.phase
            plan.answered(answer)
            clerk?.answered(answer)
            if (answer.outcome == Outcome.ANSWERED) answers++
            measure(phase, answer.atMs)
            if (first) when (plan.firstCheckPassed) {
                false -> ending = FirstCheck.Failed(CheckFail.NO_REPLY)
                true -> { holdUntil = now() + WINDOW_MS; windowFrames = 0 }
                null -> Unit
            }
            show()
        }

        private fun measure(phase: ScanPlan.Phase, at: Long) {
            val i = when (phase) { ScanPlan.Phase.SWEEP -> 0; ScanPlan.Phase.MODULES -> 1; ScanPlan.Phase.LONG_SWEEP -> 2; else -> -1 }
            if (i >= 0 && lastAt >= 0 && at > lastAt) pace[i] += (at - lastAt - pace[i]) * PACE_WEIGHT
            lastAt = at
        }

        /** About how long the part being run has left: the scan's own steps, or the long sweep. */
        private fun secondsLeft(): Int? {
            val p = plan.progress()
            val ms = when (plan.phase) {
                ScanPlan.Phase.FIRST_CHECK -> return null
                ScanPlan.Phase.SWEEP -> (p.sweepTotal - p.sweepAsked) * pace[0] + p.readTotal * pace[1]
                ScanPlan.Phase.MODULES -> (p.readTotal - p.readAsked) * pace[1]
                ScanPlan.Phase.LONG_SWEEP -> (p.longTotal - p.longAsked) * pace[2]
                ScanPlan.Phase.DONE -> 0.0
            }
            return (ms / 1_000).toInt()
        }

        fun show() = state.update {
            it.copy(
                asked = plan.asked, total = plan.total, modules = plan.modules.size, answers = answers,
                progress = plan.progress(), secondsLeft = secondsLeft(),
            )
        }
    }

    companion object {
        /** How each way the link can end pauses a scan (D54). */
        internal fun pauseFor(end: LinkEnd) = when (end) {
            LinkEnd.UNPLUGGED -> PauseWhy.PULLED_OUT
            LinkEnd.READ_FAILED -> PauseWhy.READ_FAILED
            LinkEnd.SEND_FAILED -> PauseWhy.SEND_FAILED
            LinkEnd.NOT_ANSWERING -> PauseWhy.NOT_ANSWERING
            LinkEnd.STOPPED -> PauseWhy.LET_GO
        }

        /**
         * The first check's verdict, or null when it passed: a board fault fails it; so does the car's broadcast rate in the
         * window falling below half the rate before the request. With no rate measured before (0), it passes if anything
         * at all came in the window, and fails only if nothing did.
         */
        internal fun verdict(fault: Boolean, baseline: Int, windowFrames: Int, windowMs: Int): FirstCheck.Failed? {
            val perSecond = windowFrames * 1_000 / windowMs
            return when {
                fault -> FirstCheck.Failed(CheckFail.BOARD_FAULT)
                baseline == 0 && windowFrames == 0 -> FirstCheck.Failed(CheckFail.BUS_DISTURBED)
                perSecond * 2 < baseline -> FirstCheck.Failed(CheckFail.BUS_DISTURBED)
                else -> null
            }
        }

        private const val CHECK_MS = 100L
        /** A board that has not taken `O` in this long is not ready to ask: the scan pauses. */
        internal const val NOT_READY_MS = 10_000L
        private const val WINDOW_MS = 2_000
        private const val SILENT_AFTER_MS = 2_000L
        /** A message this recent means the bus is talking. */
        private const val BUS_ALIVE_MS = 500L
        private const val VIN_WAIT_MS = 1_500
        /** A silent pause this recent, followed by a link drop, was the link's doing. */
        private const val RECLASSIFY_MS = 5_000L
        /** Starting paces, from the first scan on the car (2026-12-22): about 0.10 s a question finding modules, 0.18 s reading them. */
        private const val SWEEP_PACE_MS = 100.0
        private const val READ_PACE_MS = 180.0
        /** D46's estimate for the long sweep: about 55 ms a question. */
        private const val LONG_PACE_MS = 55.0
        private const val PACE_WEIGHT = 0.05
    }
}
