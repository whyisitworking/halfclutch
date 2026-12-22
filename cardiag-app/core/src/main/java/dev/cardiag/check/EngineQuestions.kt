package dev.cardiag.check

import dev.cardiag.asking.Answer
import dev.cardiag.asking.IsoTp
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Questions
import dev.cardiag.asking.Request

/**
 * What one check asks the engine computer, and what its answers come to. The questions, once each: 01 01 (the warning
 * light and the number of codes), 03 (stored), 07 (pending), 0A (permanent) and 18 00 FF 00 (the maker's own, as the scan
 * asks it). With [asksSpeed], for a car whose broadcasts cannot be read, the road speed (01 0D) is asked first, until it
 * has been zero for [STANDSTILL_MS], and again before each question; anything else ends the asking ([stop]).
 */
internal class EngineQuestions(val asksSpeed: Boolean, private val now: () -> Long) : Questions {
    enum class Stop {
        /** The car moves. */
        MOVING,
        /** The engine did not say how fast the car goes. */
        SPEED_UNREAD,
    }

    private val answers = ArrayList<Answer>()
    /** The road speed was asked since the last question, and was zero. */
    private var speedIsZero = false
    private var stillSince = -1L

    /** The car is known to stand still: the questions about problems are being asked. */
    var parked = !asksSpeed
        private set

    var stop: Stop? = null
        private set

    val done: Boolean get() = answers.size == CODES.size

    override val waitMs = WAIT_MS

    override fun next(): Request? = when {
        done || stop != null -> null
        !asksSpeed || speedIsZero -> CODES[answers.size]
        !parked && stillSince >= 0 && now() - stillSince < STANDSTILL_MS -> null
        else -> SPEED
    }

    override fun answered(answer: Answer) {
        if (answer.request === SPEED) return speed(answer)
        answers += answer
        speedIsZero = false
    }

    private fun speed(answer: Answer) {
        val kmh = if (answer.outcome == Outcome.ANSWERED) answer.bytes.getOrNull(2)?.toInt() else null
        when {
            kmh == null -> stop = Stop.SPEED_UNREAD
            kmh != 0 -> stop = Stop.MOVING
            else -> {
                if (stillSince < 0) stillSince = now()
                if (now() - stillSince >= STANDSTILL_MS) { parked = true; speedIsZero = true }
            }
        }
    }

    /**
     * What the answers come to, once [done]. Problems found are always told. "No problems" needs both 03 and 07 answered
     * in full, and nothing that says otherwise: a list that came broken, the warning light on, or a count of codes.
     */
    fun verdict(atMs: Long, names: CodeNames): CheckState {
        val (status, stored, pending, permanent, makers) = answers
        val confirmed = CodeList.standard(stored, Sureness.STORED)
        val noticed = CodeList.standard(pending, Sureness.PENDING)
        val lasting = CodeList.standard(permanent, Sureness.STORED)
        val own = CodeList.byStatus(makers)
        val problems = merge(listOfNotNull(confirmed, own, lasting, noticed), lasting, names)
        val said = if (status.outcome == Outcome.ANSWERED) status.bytes.getOrNull(2)?.toInt()?.and(0xFF) else null
        val light = said?.let { it and LIGHT != 0 }
        val none = confirmed?.whole == true && noticed?.whole == true && lasting?.whole != false && own?.whole != false && (said ?: 0) == 0
        return if (problems.isNotEmpty() || none) CheckState.Done(EngineCheck(atMs, problems, light)) else CheckState.NoAnswer
    }

    /** Each code once, stored ones first; one list calling it stored is enough. */
    private fun merge(lists: List<CodeList>, lasting: CodeList?, names: CodeNames): List<Problem> {
        val permanent = lasting?.codes.orEmpty().map { it.code }.toSet()
        val listed = lists.flatMap { it.codes }.sortedBy { it.sureness } // stable: within each, in the order listed
        return listed.distinctBy { it.code }.map { Problem(it.code, names.of(it.code), it.sureness, it.code in permanent) }
    }

    companion object {
        /** The engine computer's id: the first of the ids that OBD-II gives to the modules answering its broadcast (ISO 15765-4). */
        val ENGINE = IsoTp.BROADCAST_REPLIES.first - IsoTp.REPLY_OFFSET

        /** In this order; [verdict] takes the answers apart by it. */
        val CODES: List<Request> = listOf(ask(0x01, 0x01), ask(0x03), ask(0x07), ask(0x0A), ask(0x18, 0x00, 0xFF, 0x00))
        val SPEED: Request = ask(0x01, 0x0D)

        /** How long the car must have stood still. */
        const val STANDSTILL_MS = 3_000L
        /** As a scan waits for a module's answer. */
        private const val WAIT_MS = 1_500
        /** 01 01's first byte: the warning light; the other bits count the codes. */
        private const val LIGHT = 0x80

        private fun ask(vararg bytes: Int) = checkNotNull(Request.of(ENGINE, *bytes))
    }
}
