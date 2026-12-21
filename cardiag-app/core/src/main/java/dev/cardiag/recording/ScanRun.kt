package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Asker
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Questions
import dev.cardiag.asking.Request
import dev.cardiag.asking.ScanPlan
import dev.cardiag.board.BoardSession
import dev.cardiag.car.CarCheck
import dev.cardiag.live.AskedStrip
import dev.cardiag.live.LiveStats
import dev.cardiag.live.RUNNING_RPM
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The reader's side of a scan (design §2): runs the plan through an [Asker] on the board reader thread, checks the first
 * request did no harm, and pauses whenever the car moves, the bus goes quiet, the board faults or the user asks. Every
 * pause sends `L`, so the board only listens again. Storage is the [ScanClerk]'s alone; this side only hands it frames
 * and answers. [start] and [pause] may be called from any thread and reach the reader through a queue; everything else
 * runs on the reader thread, which owns [Asker] and the plan, and never waits.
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
    /** The asked rows of the Scan screen's paper, kept as the questions are answered. */
    private val strip: AskedStrip = AskedStrip(),
) {
    private sealed interface Command {
        class Begin(val ready: ScanClerk.Ready) : Command
        class Pause(val why: String) : Command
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

    // ---- the reader thread only
    /** The one asker of the board, shared with a drive's asking ([DriveAsking]); the two never ask at once. */
    var asker: Asker? = null
        private set
    private var active: Active? = null
    private var checkAt = 0L
    /** A pause pressed while the clerk was still getting the scan ready. */
    private var pauseOnBegin: String? = null

    init {
        clerk?.toReader = { ready -> hand(Command.Begin(ready)) }
        clerk?.pauseReader = { why -> hand(Command.Pause(why)) }
    }

    private fun hand(command: Command): Boolean = synchronized(lock) {
        if (attached) commands.add(command)
        attached
    }

    // ---- any thread

    /** See [Recorder.startScan]. */
    fun start(parked: Boolean?, engineRunning: Boolean?) {
        val clerk = clerk ?: return
        synchronized(lock) {
            if (state.value.running) return
            refusal()?.let { why -> state.update { it.copy(canStart = false, why = why) }; return }
            val ids = stats.broadcastIds() ?: return
            val snap = stats.snapshot()
            val known = snap.known == true
            val engine = if (known) {
                if ((snap.engine ?: 0f) < RUNNING_RPM) OFF else RUNNING
            } else {
                if (parked == null || engineRunning == null) { state.update { it.copy(needsAnswers = true) }; return }
                if (!parked) { parkRefused = true; state.update { it.copy(why = PARK_FIRST) }; return }
                if (engineRunning) RUNNING else OFF
            }
            parkRefused = false
            startedKnown = known
            stopDrive()
            state.update {
                // a scan just paused may still be being closed: it stays unshareable until it is
                // the progress shown stays until the clerk has the scan ready, so a refused Continue still says where it was
                ScanState(
                    running = true, engine = engine, status = it.status, firstCheck = null, open = it.open, asked = it.asked, total = it.total,
                    modules = it.modules, answers = it.answers, phase = it.phase, part = it.part, partTotal = it.partTotal, found = it.found,
                )
            }
            clerk.begin(
                ScanClerk.Start(
                    ids, engine, if (known) snap.engine else null, if (known) snap.coolant else null, boardVersion,
                    if (known) engineId else null,
                ),
            )
        }
    }

    /** See [Recorder.pauseScan]. */
    fun pause() { hand(Command.Pause(PAUSED)) }

    /** Why Scan cannot be pressed now, or null. */
    private fun refusal(): String? {
        val s = session ?: return "No board"
        if (!s.asks) return "Board too old to ask"
        if (clerk == null) return "Nowhere to keep scans"
        if (link() != Link.LISTENING) return if (link() == Link.SILENT) "The car is silent" else "No board"
        if (stats.broadcastIds() == null) return "Listening to the car…"
        val snap = stats.snapshot()
        if (snap.known == true) {
            val speed = snap.speed ?: return "Reading the car's speed…"
            if (speed > 0f) return "Stop the car first"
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

    /** The board is gone, or let go: a scan in hand pauses as unplugged. */
    fun detached() {
        val left = synchronized(lock) {
            attached = false
            buildList { while (true) add(commands.poll() ?: break) }
        }
        if (active != null) pause("unplugged")
        for (c in left) if (c is Command.Begin) {
            clerk?.pause("unplugged", c.ready.plan.asked, c.ready.plan.modules)
            state.update { it.copy(running = false, status = "paused: unplugged") }
        }
        asker = null
        session = null
        state.update { it.copy(canStart = false, why = "No board", needsAnswers = false) }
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
            a.plan.phase == ScanPlan.Phase.FIRST_CHECK -> a.ending = "failed: board fault"
            else -> pause("board fault")
        }
    }

    fun tick() {
        while (true) when (val c = commands.poll() ?: break) {
            is Command.Begin -> begin(c.ready)
            is Command.Pause -> {
                val a = active
                if (a == null) { if (state.value.running) pauseOnBegin = c.why }
                else if (c.why == PAUSED) a.draining = true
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
                    if (a.holdUntil < 0 && t - stats.lastFrameAt < BUS_ALIVE_MS) { pause("speed unknown"); return }
                }
                else if (speed > 0f) { pause("moving"); return }
            }
            // during the first check's window a quiet bus is the check's own verdict
            if (a.holdUntil < 0 && t - stats.lastFrameAt > SILENT_AFTER_MS) { pause("silent"); return }
        }
        val k = asker ?: return
        // let go of, or going: nothing more is sent; detached() pauses the scan
        if (session?.stopping != false) return
        k.tick()
        if (active !== a) return
        a.ending?.let { finish(it); return }
        if (k.busy) return
        if (a.draining) pause(PAUSED)
        else if (a.plan.phase == ScanPlan.Phase.DONE && a.holdUntil < 0) finish(null)
    }

    private fun begin(ready: ScanClerk.Ready) {
        val s = session
        val k = asker
        val why = pauseOnBegin
        pauseOnBegin = null
        if (s == null || k == null || !s.asks || why != null) {
            val because = why ?: "board cannot ask"
            clerk?.pause(because, ready.plan.asked, ready.plan.modules)
            state.update { it.copy(running = false, status = "paused: $because") }
            return
        }
        // reply ids this scan heard before, on a board that may not have heard them yet: never asked
        ready.heard.forEach(k::heard)
        val a = Active(ready.plan, ready.engine == OFF, ready.answers, startedKnown)
        active = a
        s.startAsking()
        k.questions = a
        state.update {
            it.copy(running = true, status = "running", firstCheck = ready.firstCheck, engine = ready.engine, why = null, canStart = false)
        }
        a.show()
        a.drawRows()
    }

    /** The first check had its answer; 2 s later: was there a board fault, and did the car keep talking as before? */
    private fun verdict(a: Active) {
        when (val failed = verdict(a.windowFault, a.baseline, a.windowFrames, WINDOW_MS)) {
            null -> {
                a.holdUntil = -1
                clerk?.firstCheck(PASSED, a.plan.asked, a.plan.modules)
                state.update { it.copy(firstCheck = PASSED) }
                a.show()
                a.drawRows()
            }
            else -> finish(failed)
        }
    }

    /** Back to listening only: the scan is kept, to be continued. */
    private fun pause(why: String) {
        val a = active ?: return
        quiet()
        clerk?.pause(why, a.plan.asked, a.plan.modules)
        state.update { it.copy(running = false, status = "paused: $why") }
    }

    /** The scan is over: done, or stopped for good by a failed first check ([firstCheck]). */
    private fun finish(firstCheck: String?) {
        val a = active ?: return
        quiet()
        // the state first: the clerk sets the next hint after it, from storage, and must not be overwritten
        state.update {
            it.copy(
                running = false, status = DONE, asked = a.plan.asked, total = a.plan.asked, modules = a.plan.modules.size,
                answers = a.answers, firstCheck = firstCheck ?: it.firstCheck, next = null,
            )
        }
        clerk?.done(firstCheck, a.plan.asked, a.plan.modules)
    }

    private fun quiet() {
        val a = active
        active = null
        strip.asking(null)
        a?.drawRows()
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
        val engine = if (snap.known == true) snap.engine?.let { if (it < RUNNING_RPM) OFF else RUNNING } else null
        state.update {
            if (it.running) it
            else it.copy(
                canStart = why == null, why = why ?: if (parkRefused) PARK_FIRST else null,
                needsAnswers = why == null && unknownCar, engine = engine ?: if (unknownCar) null else it.engine,
            )
        }
    }

    /** The scan in hand: the plan, and what the asker is given. */
    private inner class Active(val plan: ScanPlan, val engineOff: Boolean, var answers: Int, val knownCar: Boolean) : Questions {
        /** Until when the first check's verdict waits; -1 when it is not waiting. */
        var holdUntil = -1L
        var baseline = 0
        var windowFrames = 0
        var windowFault = false
        /** The user paused: the request in flight is let finish, nothing more is sent. */
        var draining = false
        /** Set when the scan must end; acted on in [tick], not inside the asker. */
        var ending: String? = null
        private var sweep22 = false
        /** The row the request in flight belongs to, the first check's label once asked, and what the module is asked. */
        private var rowAsked = AskedStrip.SWEEP
        private var checkLabel: String? = null
        private var service: Int? = null

        override val waitMs: Int get() = plan.waitMs

        override fun next(): Request? {
            if (holdUntil >= 0 || draining || ending != null) return null
            val first = plan.phase == ScanPlan.Phase.FIRST_CHECK
            val r = plan.next() ?: return null
            if (first) baseline = stats.snapshot().framesPerSecond
            rowAsked = when (plan.phase) {
                ScanPlan.Phase.FIRST_CHECK -> { checkLabel = hex(r.to); AskedStrip.CHECK }
                ScanPlan.Phase.SWEEP -> AskedStrip.SWEEP
                else -> { service = r.service; r.to }
            }
            strip.asking(rowAsked)
            drawRows()
            if (!sweep22 && r.service == 0x22 && r.payload.let { (it[1].toInt() and 0xFF shl 8) or (it[2].toInt() and 0xFF) } !in PROBES_22) {
                sweep22 = true
                if (engineOff) state.update { it.copy(next = LONG_PART) }
            }
            return r
        }

        override fun answered(answer: Answer) {
            val first = plan.phase == ScanPlan.Phase.FIRST_CHECK
            plan.answered(answer)
            clerk?.answered(answer)
            strip.answered(rowAsked, kindOf(answer.outcome), answer.bytes.size, answer.atMs)
            if (answer.outcome == Outcome.ANSWERED) answers++
            if (first) when (plan.firstCheckPassed) {
                false -> ending = "failed: no reply"
                true -> { holdUntil = now() + WINDOW_MS; windowFrames = 0 }
                null -> Unit
            }
            show()
            drawRows()
        }

        fun show() = state.update {
            it.copy(
                asked = plan.asked, total = plan.total, modules = plan.modules.size, answers = answers, phase = if (checking) "first check" else phaseText(plan.phase),
                part = plan.sweepAsked, partTotal = plan.sweepTotal, found = plan.modules.toList(),
            )
        }

        /** The first check, until its verdict 2 s after its answer. */
        private val checking get() = plan.phase == ScanPlan.Phase.FIRST_CHECK || holdUntil >= 0

        /** D49's asked rows: the first check alone until its verdict, the sweep beside the modules it found, then each module saying what it is asked. */
        fun drawRows() {
            val phase = plan.phase
            val asking = plan.module
            val askingAt = plan.modules.indexOf(asking)
            strip.show(buildList {
                val check = checkLabel
                if (check != null && (checking || plan.firstCheckPassed == false)) {
                    add(AskedStrip.Row(AskedStrip.CHECK, check, if (plan.firstCheckPassed == false) "Failed" else "Check"))
                }
                if (checking) return@buildList
                if (phase == ScanPlan.Phase.SWEEP) add(AskedStrip.Row(AskedStrip.SWEEP, "7xx", "Sweep"))
                plan.modules.forEachIndexed { i, m ->
                    val line = when {
                        phase == ScanPlan.Phase.DONE -> "Done"
                        phase != ScanPlan.Phase.MODULES -> "Found"
                        m == asking -> service?.let { "Mode %02X".format(it) } ?: "Found"
                        i < askingAt -> "Done"
                        else -> "Found"
                    }
                    add(AskedStrip.Row(m, hex(m), line))
                }
            })
        }
    }

    companion object {
        private fun hex(id: Int) = "%03X".format(id)

        private fun phaseText(phase: ScanPlan.Phase) = when (phase) {
            ScanPlan.Phase.FIRST_CHECK -> "first check"
            ScanPlan.Phase.SWEEP -> "sweep"
            ScanPlan.Phase.MODULES, ScanPlan.Phase.DONE -> "modules"
        }

        /** A reply that came, even cut short or from another id, is drawn as answered (D49); it is told apart in results.csv. */
        internal fun kindOf(outcome: Outcome) = when (outcome) {
            Outcome.REFUSED -> AskedStrip.REFUSED
            Outcome.NO_REPLY -> AskedStrip.NO_REPLY
            Outcome.ANSWERED, Outcome.CUT_SHORT, Outcome.GAP, Outcome.OTHER_ID -> AskedStrip.ANSWERED
        }

        /**
         * The first check's verdict, or null when it passed: a board fault fails it; so does the car's broadcast rate in the
         * window falling below half the rate before the request. With no rate measured before (0), it passes if anything
         * at all came in the window, and fails only if nothing did.
         */
        internal fun verdict(fault: Boolean, baseline: Int, windowFrames: Int, windowMs: Int): String? {
            val perSecond = windowFrames * 1_000 / windowMs
            return when {
                fault -> "failed: board fault"
                baseline == 0 && windowFrames == 0 -> "failed: bus disturbed"
                perSecond * 2 < baseline -> "failed: bus disturbed"
                else -> null
            }
        }

        const val OFF = "off"
        const val RUNNING = "running"
        const val DONE = "done"
        const val PASSED = "passed"
        const val PAUSED = "paused"
        const val PARK_FIRST = "Park the car first"
        const val LONG_PART = "Start the engine: the next part takes about an hour"
        private val PROBES_22 = setOf(0xF190, 0xF187, 0xF189, 0xF18C)
        private const val CHECK_MS = 100L
        private const val WINDOW_MS = 2_000
        private const val SILENT_AFTER_MS = 2_000L
        /** A message this recent means the bus is talking. */
        private const val BUS_ALIVE_MS = 500L
    }
}
