package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Asker
import dev.cardiag.asking.Backoff
import dev.cardiag.asking.DriveQuestions
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Questions
import dev.cardiag.asking.Request
import dev.cardiag.board.BoardSession
import dev.cardiag.car.CarCheck
import dev.cardiag.drive.AskingSummary
import dev.cardiag.live.LiveStats
import dev.cardiag.live.RUNNING_RPM
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The reader's side of asking during a drive (design §3). When a drive is being recorded on a board that asks, and the
 * car is known by its broadcast ids, it asks the [ScanClerk] for the drive's questions (built there, from the car's
 * scans, never on this thread). With them it opens the board to ask (`O`) and runs them through the board's one asker,
 * as the lane behind the scan and the engine check ([BoardAsking]): no two ever ask at once. A check borrows the board
 * for a moment: the drive then goes on with the same questions and [Backoff]. A [Backoff] decides when to stop. Asking
 * stops (`L`) when the drive ends, a scan starts, the board is let go, or a rule turns it off. A board fault is judged 3 s later: if the
 * car went quiet around it, or its engine was starting, it is expected; otherwise asking is off for the drive. Counts go
 * to the [DriveClerk] for the drive's notes, and how the asking ended to the [ScanClerk] for the car's file.
 * Everything here runs on the reader thread except [ScanClerk.toDriveReader], which only queues.
 */
internal class DriveAsking(
    private val stats: LiveStats,
    private val scans: ScanClerk?,
    private val drives: DriveClerk,
    /** The drive being recorded, or null. */
    private val drive: () -> String?,
    private val board: BoardAsking,
    private val now: () -> Long,
) : BoardAsking.Lane {
    private enum class Phase {
        IDLE, WAITING, ASKING,
        /** A lane ahead has the board; the drive goes on asking when it is free. */
        LENT,
    }

    /** Counts for one drive, kept across a cable pulled and put back. */
    private class Tally(val drive: String) {
        var sent = 0
        var answered = 0
        var missed = 0
        var cutShort = 0
        var onMs = 0L
        var since = 0L
    }

    /** Guards [attached] against the clerk handing over questions as the board goes. */
    private val lock = Any()
    private var attached = false
    private val ready = ConcurrentLinkedQueue<ScanClerk.DriveReady>()

    init {
        scans?.toDriveReader = { r -> synchronized(lock) { if (attached) ready.add(r) } }
    }

    // ---- the reader thread only
    private var session: BoardSession? = null
    private var phase = Phase.IDLE
    private var token = 0
    /** The drive being asked for, or waited for. */
    private var forDrive: String? = null
    /** A drive whose asking is over for good: off, or nothing to ask. */
    private var doneFor: String? = null
    private var car: String? = null
    private var questions: DriveQuestions? = null
    private var backoff: Backoff? = null
    private var tally: Tally? = null
    private var lastSends = 0
    /** Before this, a drive whose board was not ready to ask does not try again. */
    private var retryAt = Long.MIN_VALUE
    /** When a board fault was heard, or -1; it is judged [FAULT_WINDOW_MS] later. */
    private var faultAt = -1L
    private var quietSeen = false
    private var lastCarAt = Long.MIN_VALUE / 2
    private var engineWasBelow = false
    private var engineRoseAt = Long.MIN_VALUE / 2
    private var checkAt = 0L
    /** The drive, and its car, that was still asking when the board left; how it ended is told once it is seen to end. */
    private var leftDrive: String? = null
    private var leftCar: String? = null

    fun attached(session: BoardSession) {
        synchronized(lock) {
            ready.clear()
            attached = true
        }
        this.session = session
        phase = Phase.IDLE
        faultAt = -1
    }

    /** The board is gone, or let go. A drive that goes on when it comes back asks again. */
    fun detached() {
        synchronized(lock) {
            attached = false
            ready.clear()
        }
        val asking = phase == Phase.ASKING || phase == Phase.LENT
        if (phase == Phase.ASKING) {
            quiet()
            report()
        }
        if (asking) {
            leftDrive = forDrive
            leftCar = car
        }
        phase = Phase.IDLE
        session = null
    }

    /** Wants the board from asking the clerk for the drive's questions until its asking ends. */
    override fun wants() = phase != Phase.IDLE

    override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        if (CarCheck.isBroadcast(id)) lastCarAt = now()
        if (phase == Phase.ASKING) board.asker?.onFrame(id, data, length)
    }

    override fun onStatus(flags: Int) {
        if (flags and BoardSession.TX_FAULT == 0 || phase != Phase.ASKING || faultAt >= 0) return
        val t = now()
        faultAt = t
        quietSeen = !busAlive(t)
        // the request in flight is let go: its missing reply is not a miss
        board.listenOnly(this)
        report()
    }

    override fun tick() {
        while (true) onReady(ready.poll() ?: break)
        val s = session ?: return
        val d = drive()
        leftDrive?.let { left ->
            // ended while the board was away (its cable never came back in time), still asking: it breaks a run of faults.
            // Carried on instead, its asking is told about when it ends.
            if (d != left) leftCar?.let { scans?.driveAsked(it, offByFault = false) }
            leftDrive = null
        }
        if (phase != Phase.IDLE && d != forDrive) ended()
        if (!board.mayAsk(this)) {
            // a lane ahead taking the board has already made a drive that asks yield, unless it began to want it just now
            if (phase == Phase.ASKING) { board.close(this); yielded() }
            if (phase == Phase.WAITING) phase = Phase.IDLE
        }
        when (phase) {
            Phase.IDLE -> {
                val clerk = scans ?: return
                if (d == null || d == doneFor || !s.asks || s.stopping || !board.mayAsk(this) || now() < retryAt) return
                val ids = stats.broadcastIds() ?: return
                forDrive = d
                phase = Phase.WAITING
                clerk.driveQuestions(++token, ids)
            }
            Phase.WAITING -> Unit
            Phase.ASKING -> ask(s)
            Phase.LENT -> resume(s)
        }
    }

    private fun onReady(r: ScanClerk.DriveReady) {
        if (phase != Phase.WAITING || r.token != token) return
        val d = forDrive ?: return
        car = r.car
        val q = r.questions
        if (q == null) {
            phase = Phase.IDLE
            doneFor = d
            if (r.offForCar) report(Tally(d), on = false, why = OFF_FOR_CAR)
            return
        }
        val k = board.asker
        if (session == null || k == null) { phase = Phase.IDLE; return }
        try {
            if (!board.open(this, ours)) { phase = Phase.IDLE; return }
        } catch (_: IOException) {
            // not tried again in this drive: the board would only be asked to open again and again
            phase = Phase.IDLE
            doneFor = d
            report(tally?.takeIf { it.drive == d } ?: Tally(d), on = false, why = BOARD_ERROR)
            return
        }
        questions = q
        backoff = Backoff(now)
        faultAt = -1
        val tl = tally?.takeIf { it.drive == d } ?: Tally(d)
        tally = tl
        goOn(k, tl)
    }

    /** Asks from now on; what others sent meanwhile is not the drive's. */
    private fun goOn(k: Asker, tl: Tally) {
        tl.since = now()
        lastSends = k.sends
        phase = Phase.ASKING
        report()
    }

    /** The board is free again: the drive goes on where it was. */
    private fun resume(s: BoardSession) {
        if (faultAt >= 0 && !busAlive(now())) quietSeen = true
        val k = board.asker ?: return
        val tl = tally ?: return
        if (s.stopping || !board.mayAsk(this)) return
        // a fault heard just before is judged first; the board is opened after that
        if (faultAt < 0) try { if (!board.open(this, ours)) return } catch (_: IOException) { return }
        goOn(k, tl)
    }

    private fun ask(s: BoardSession) {
        val k = board.asker ?: return
        val b = backoff ?: return
        val t = now()
        if (t >= checkAt) { checkAt = t + CHECK_MS; watchEngine(t) }
        if (faultAt >= 0) {
            if (!busAlive(t)) quietSeen = true
            if (t - faultAt < FAULT_WINDOW_MS) return
            val starting = engineRoseAt >= faultAt - STARTING_MS
            b.fault(busAlive = !quietSeen && busAlive(t), engineStarting = starting)
            faultAt = -1
            if (!b.off) {
                if (s.stopping) return
                try { if (!board.open(this, ours)) { board.close(this); yielded(); return } } catch (_: IOException) { return }
            }
        }
        if (b.off) { off(b); return }
        if (s.stopping) return
        // until the board takes `O` (it may refuse it just after it is plugged in, and is asked again), nothing is sent
        if (!board.ready()) return
        k.tick()
        if (k.sends != lastSends) {
            tally?.let { it.sent += k.sends - lastSends }
            lastSends = k.sends
            report()
        }
        if (b.off) off(b)
    }

    /** The board has not taken `O`: asking stops for now, and is tried again [NOT_READY_RETRY_MS] later in the drive. */
    override fun notReady() {
        quiet()
        retryAt = now() + NOT_READY_RETRY_MS
        report(why = NOT_READY)
    }

    /** Off for the rest of the drive. */
    private fun off(b: Backoff) {
        quiet()
        phase = Phase.IDLE
        doneFor = forDrive
        report(on = false, why = b.why)
        if (b.offByFault) car?.let { scans?.driveAsked(it, offByFault = true) }
    }

    /** Stops asking: the asker is let go and the board listens only. */
    private fun quiet() {
        tally?.let { it.onMs += now() - it.since }
        phase = Phase.IDLE
        board.close(this)
    }

    /** The board was taken for a check or a scan. A scan also ends the drive, and so its asking ([ended]). */
    override fun yielded() {
        tally?.let { it.onMs += now() - it.since }
        phase = Phase.LENT
        report()
    }

    /** The drive ended; if it was asking until then, its asking ends still on. */
    private fun ended() {
        val asking = phase == Phase.ASKING || phase == Phase.LENT
        if (phase == Phase.ASKING) quiet()
        phase = Phase.IDLE
        if (!asking) return
        report()
        car?.let { scans?.driveAsked(it, offByFault = false) }
    }

    private fun report(tl: Tally? = tally, on: Boolean = true, why: String? = null) {
        tl ?: return
        val onMs = tl.onMs + if (phase == Phase.ASKING) now() - tl.since else 0
        val perSecond = if (onMs > 0) tl.sent * 1_000f / onMs else 0f
        drives.asking(tl.drive, AskingSummary(on, why, tl.sent, tl.answered, tl.missed, perSecond, tl.cutShort))
    }

    private fun busAlive(t: Long) = t - lastCarAt <= QUIET_MS

    /** On a car the app knows: when its engine last rose from stopped. */
    private fun watchEngine(t: Long) {
        val snap = stats.snapshot()
        if (snap.known != true) return
        val rpm = snap.engine ?: return
        if (rpm < RUNNING_RPM) engineWasBelow = true
        else if (engineWasBelow) { engineWasBelow = false; engineRoseAt = t }
    }

    /** What the asker is given: the drive's questions, held back while paused, faulted or the car is quiet. */
    private val ours = object : Questions {
        override val waitMs: Int get() = questions?.waitMs ?: DriveQuestions.WAIT_MS

        override fun next(): Request? {
            val q = questions ?: return null
            val b = backoff ?: return null
            if (!b.asking || faultAt >= 0 || !busAlive(now())) return null
            return q.next()
        }

        override fun answered(answer: Answer) {
            val q = questions ?: return
            // never sent (the car uses that id, or the board refused it): the questions drop it; neither answered nor missed
            q.answered(answer)
            if (answer.outcome == Outcome.NOT_SENT) return
            val tl = tally ?: return
            if (answer.outcome == Outcome.CUT_SHORT || answer.outcome == Outcome.GAP) tl.cutShort++
            if (answer.outcome.replyCame) { tl.answered++; backoff?.answered() }
            else { tl.missed++; if (busAlive(now())) backoff?.missed() }
            report()
        }
    }

    private companion object {
        const val OFF_FOR_CAR = "off for this car"
        const val BOARD_ERROR = "board error"
        const val NOT_READY = "paused: board not ready"
        const val NOT_READY_RETRY_MS = 60_000L
        /** A car message this recent means the bus is alive. */
        const val QUIET_MS = 500L
        /** A fault is judged this long after it: a bus gone quiet in it is key-off or cranking. */
        const val FAULT_WINDOW_MS = 3_000L
        /** The engine rose from stopped this close before the fault: it was starting. */
        const val STARTING_MS = 3_000L
        const val CHECK_MS = 100L
    }
}
