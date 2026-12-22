package dev.cardiag.check

import dev.cardiag.asking.Answer
import dev.cardiag.asking.IsoTp
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Questions
import dev.cardiag.asking.Request

/**
 * What one check asks the engine computer, and what its answers come to. The questions, in order: 01 01 (the warning
 * light and the number of codes), 03 (stored), 07 (pending), 0A (permanent) and 18 00 FF 00 (the maker's own, as the scan
 * asks it). Each is asked once, and once more if no reply came, the request was never sent, or the engine refused it
 * only for now.
 */
internal class EngineQuestions : Questions {
    private val answers = ArrayList<Answer>()
    /** The question in hand has been asked again. */
    private var again = false

    val done: Boolean get() = answers.size == CODES.size

    override val waitMs = WAIT_MS

    override fun next(): Request? = CODES.getOrNull(answers.size)

    override fun answered(answer: Answer) {
        val unknown = answer.outcome == Outcome.NO_REPLY || answer.outcome == Outcome.NOT_SENT ||
            answer.outcome == Outcome.REFUSED && !answer.refusedForGood
        again = unknown && !again
        if (!again) answers += answer
    }

    /**
     * What the answers come to: all of them once [done], or those that came if the asking was given up before. Problems
     * found are always told. "No problems" is always a full answer: 03 and 07 answered in full, 0A and 18 too or refused for
     * good, and 01 01 answered with the light off and no codes counted, or refused for good.
     */
    fun verdict(atMs: Long, names: CodeNames): CheckState {
        val status = answers.getOrNull(0)
        val stored = answers.getOrNull(1)?.let { CodeList.standard(it, Sureness.STORED) }
        val pending = answers.getOrNull(2)?.let { CodeList.standard(it, Sureness.PENDING) }
        val permanent = answers.getOrNull(3)?.let { CodeList.standard(it, Sureness.STORED) }
        val makers = answers.getOrNull(4)?.let { CodeList.byStatus(it) }
        val problems = merge(listOfNotNull(stored, makers, permanent, pending), permanent, names)
        val said = if (status?.outcome == Outcome.ANSWERED) status.bytes.getOrNull(2)?.toInt()?.and(0xFF) else null
        val listsCame = stored?.whole == true && pending?.whole == true && (permanent?.whole ?: refused(3)) && (makers?.whole ?: refused(4))
        val none = listsCame && if (said != null) said == 0 else refused(0)
        if (problems.isEmpty() && !none) return CheckState.NoAnswer
        val complete = listsCame && if (said != null) said and LIGHT.inv() == stored?.codes?.size else refused(0)
        return CheckState.Done(EngineCheck(atMs, problems, light = said?.let { it and LIGHT != 0 }, complete))
    }

    /** The engine said it does not answer that question. */
    private fun refused(question: Int) = answers.getOrNull(question)?.refusedForGood == true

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

        /** As a scan waits for a module's answer. */
        private const val WAIT_MS = 1_500
        /** 01 01's first byte: the warning light; the other bits count the codes. */
        private const val LIGHT = 0x80

        private fun ask(vararg bytes: Int) = checkNotNull(Request.of(ENGINE, *bytes))
    }
}
