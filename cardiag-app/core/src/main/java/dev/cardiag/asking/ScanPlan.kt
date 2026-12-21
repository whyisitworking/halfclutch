package dev.cardiag.asking

/**
 * What a scan asks, in what order, and how a stopped scan picks up again (spec §1–§2). Read-only: every request
 * is built with [Request.of]. One question at a time; [next] hands out the same request until it is [answered].
 * Order: a first check, a sweep of every module id with `01 00`, `1A 80` and `22 F190` (D52), then each module that answered anything,
 * in the order found, gets its whole list of questions (see [ModuleQuestions]).
 * Confined to the one thread that drives the asker. The car's own ids are never named here: [engineId] comes in.
 */
class ScanPlan(private val firstCheck: Boolean, private val engineId: Int?) : Questions {
    init { require(engineId == null || (engineId in MODULE_IDS && engineId != BROADCAST)) { "engine id $engineId is not a module request id" } }

    enum class Phase { FIRST_CHECK, SWEEP, MODULES, DONE }

    var phase: Phase = if (firstCheck) Phase.FIRST_CHECK else Phase.SWEEP
        private set

    private val found = mutableListOf<Int>()
    val modules: List<Int> get() = found

    /** How many answers have been taken so far. */
    var asked: Int = 0
        private set

    /** How many of the answers given to [resume] were accepted; 0 for a plan that was not resumed. */
    var resumedAnswers: Int = 0
        private set

    /** null until the first check is answered; false stops the scan. */
    var firstCheckPassed: Boolean? = null
        private set

    private var pending: Request? = null
    private var sweepIds: IntArray = IntArray(0)
    private var sweepAt = 0 // index over sweepIds.size * SWEEP_QUESTIONS: 01 00, 1A 80, then 22 F190 for each id
    private var moduleAt = 0
    private var current: ModuleQuestions? = null

    init { if (!firstCheck) startSweep() }

    override val waitMs: Int get() = if (phase == Phase.SWEEP) SWEEP_WAIT_MS else WAIT_MS

    /** The sweep's own questions: how many it has, and how many are answered. */
    val sweepTotal: Int get() = sweepIds.size * SWEEP_QUESTIONS
    val sweepAsked: Int get() = sweepAt

    /** The module being asked its list, in [Phase.MODULES]. */
    val module: Int? get() = if (phase == Phase.MODULES) found.getOrNull(moduleAt) else null

    /** An estimate for the user: what is already planned, growing as lists and Mode 22 open up. */
    val total: Int get() {
        val inFlight = if (pending != null) 1 else 0
        val rest = when (phase) {
            Phase.FIRST_CHECK -> if (pending == null) 1 else 0
            Phase.SWEEP -> sweepIds.size * SWEEP_QUESTIONS - sweepAt + found.size * ModuleQuestions.BASE
            Phase.MODULES -> (current?.remaining() ?: 0) + (found.size - moduleAt - 1).coerceAtLeast(0) * ModuleQuestions.BASE
            Phase.DONE -> 0
        }
        return asked + inFlight + rest
    }

    override fun next(): Request? {
        pending?.let { return it }
        val r = generate() ?: return null
        pending = r
        return r
    }

    private fun generate(): Request? {
        while (true) when (phase) {
            Phase.DONE -> return null
            Phase.FIRST_CHECK -> return if (firstCheckPassed == null) Request.of(engineId ?: BROADCAST, 0x01, 0x00) else null
            Phase.SWEEP -> {
                if (sweepAt >= sweepIds.size * SWEEP_QUESTIONS) { startModules(); continue }
                val id = sweepIds[sweepAt / SWEEP_QUESTIONS]
                return when (sweepAt % SWEEP_QUESTIONS) {
                    0 -> Request.of(id, 0x01, 0x00)
                    1 -> Request.of(id, 0x1A, 0x80)
                    else -> Request.of(id, 0x22, 0xF1, 0x90) // a module that speaks only UDS (D52)
                }
            }
            Phase.MODULES -> {
                val m = current
                if (m == null) { phase = Phase.DONE; continue }
                val r = m.next()
                if (r != null) return r
                if (++moduleAt < found.size) current = ModuleQuestions(found[moduleAt]) else { current = null; phase = Phase.DONE }
            }
        }
    }

    override fun answered(answer: Answer) {
        val p = pending ?: return
        if (p.to != answer.request.to || !p.payload.contentEquals(answer.request.payload)) return
        pending = null
        apply(answer)
    }

    private fun apply(a: Answer) {
        asked++
        when (phase) {
            Phase.FIRST_CHECK -> {
                val passed = a.outcome == Outcome.ANSWERED || a.outcome == Outcome.REFUSED
                firstCheckPassed = passed
                if (!passed) { phase = Phase.DONE; return }
                // an unknown car was asked on the broadcast: the module that answered sits 8 below its reply id
                val id = if (a.request.to == BROADCAST) a.from - 8 else a.request.to
                if (id in MODULE_IDS && id != BROADCAST) found += id
                startSweep()
            }
            Phase.SWEEP -> {
                if (a.outcome in HEARD) { val id = a.request.to; if (id !in found) found += id }
                sweepAt++
            }
            Phase.MODULES -> current?.answered(a)
            Phase.DONE -> {}
        }
    }

    private fun startSweep() {
        phase = Phase.SWEEP
        sweepIds = MODULE_IDS.filter { it != BROADCAST && it !in found }.toIntArray()
    }

    private fun startModules() {
        phase = Phase.MODULES
        moduleAt = 0
        current = found.firstOrNull()?.let { ModuleQuestions(it) }
    }

    companion object {
        private const val BROADCAST = 0x7DF
        private val MODULE_IDS = 0x700..0x7F7
        private const val SWEEP_WAIT_MS = 150
        /** 01 00, 1A 80 and 22 F190 at each id. */
        private const val SWEEP_QUESTIONS = 3
        private const val WAIT_MS = 1_500

        /** A module "answered anything" if something of a reply came back, even a refusal or a short or odd one. */
        private val HEARD = setOf(Outcome.ANSWERED, Outcome.REFUSED, Outcome.OTHER_ID, Outcome.CUT_SHORT, Outcome.GAP)

        /**
         * The plan as it was after [done] (answers in the order they were taken). The answers are replayed through
         * the same logic without being handed out again, so the later questions come in the same order as in a scan
         * that never stopped. Each step is constant time. Replay stops at the first answer the plan would not have
         * asked (or when the plan has nothing more to ask): the plan is then positioned there and [resumedAnswers]
         * says how many of [done] were accepted. It never throws for a bad list: a long scan keeps what it can.
         * An unknown car (engineId null) needs [Answer.from] on the first-check answer.
         */
        fun resume(firstCheck: Boolean, engineId: Int?, done: List<Answer>): ScanPlan {
            val plan = ScanPlan(firstCheck, engineId)
            for (a in done) {
                val r = plan.next() ?: break
                if (r.to != a.request.to || !r.payload.contentEquals(a.request.payload)) break
                plan.answered(a)
                plan.resumedAnswers++
            }
            return plan
        }
    }
}
