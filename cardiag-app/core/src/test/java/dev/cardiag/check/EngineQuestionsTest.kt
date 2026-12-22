package dev.cardiag.check

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineQuestionsTest {
    private val names = CodeNames(mapOf("P0401" to "EGR too low"))

    private fun answer(r: Request, reply: String?, outcome: Outcome = Outcome.ANSWERED): Answer {
        if (reply == null) return Answer(r, Outcome.NO_REPLY, null, 0, ByteArray(0), 0)
        val b = reply.split(" ").map { it.toInt(16).toByte() }.toByteArray()
        return if (b[0] == 0x7F.toByte()) Answer(r, Outcome.REFUSED, b[2].toInt(), b.size, b, 0) else Answer(r, outcome, null, b.size, b, 0)
    }

    /** What the answers to 01 01, 03, 07, 0A and 18 come to; null is silence, 7F a refusal. */
    private fun verdict(light: String? = "41 01 00 0F 80 00", stored: String? = "43 00", pending: String? = "47 00", permanent: String? = "7F 0A 11", makers: String? = "58 00"): CheckState {
        val q = EngineQuestions()
        for (reply in listOf(light, stored, pending, permanent, makers)) {
            val asked = q.next()!!
            q.answered(answer(asked, reply))
            if (q.next() === asked) q.answered(answer(asked, reply))
        }
        assertTrue(q.done)
        assertNull(q.next())
        return q.verdict(77, names)
    }

    private fun problems(s: CheckState) = (s as CheckState.Done).check.problems

    @Test fun asksTheEngineTheFiveQuestionsOnce() {
        val sent = EngineQuestions.CODES.map { it.slcan() }
        assertEquals(listOf("t7E080201010000000000", "t7E080103000000000000", "t7E080107000000000000", "t7E08010A000000000000", "t7E08041800FF00000000"), sent)
    }

    /** The scan of 2026-12-22, byte for byte: 41 01 00 0F 80 00, 43 00, 47 00, 0A refused with 0x11, 58 00. */
    @Test fun theCarsOwnAnswersAreNoProblems() =
        assertEquals(CheckState.Done(EngineCheck(77, emptyList(), light = false, complete = true)), verdict())

    @Test fun noProblemsNeedsBothListsInFull() {
        assertEquals(CheckState.NoAnswer, verdict(stored = null))
        assertEquals(CheckState.NoAnswer, verdict(pending = null))
        assertEquals(CheckState.NoAnswer, verdict(pending = "7F 07 11"))
        assertEquals(CheckState.NoAnswer, verdict(stored = "43 02"))
        assertEquals(CheckState.NoAnswer, verdict(null, null, null, null, null))
        // the others may be silent or refused
        assertEquals(CheckState.Done(EngineCheck(77, emptyList(), light = null, complete = true)), verdict(light = "7F 01 12", makers = "7F 18 11"))
        assertEquals("the light and the count never came", CheckState.NoAnswer, verdict(light = null))
        assertEquals("not now", CheckState.NoAnswer, verdict(light = "7F 01 22"))
        assertEquals("the permanent list never came", CheckState.NoAnswer, verdict(permanent = null))
        assertEquals("the maker's list never came", CheckState.NoAnswer, verdict(makers = null))
    }

    @Test fun nothingThatSaysOtherwise() {
        assertEquals("the light is on", CheckState.NoAnswer, verdict(light = "41 01 80 07 65 00"))
        assertEquals("a code is counted", CheckState.NoAnswer, verdict(light = "41 01 01 07 65 00"))
        assertEquals("the maker's list is broken", CheckState.NoAnswer, verdict(makers = "58 01"))
    }

    @Test fun problemsFoundAreToldWhateverElseIsMissing() {
        assertEquals(listOf(Problem("P1188", null, Sureness.STORED)), problems(verdict(light = null, stored = null, pending = null, makers = "58 01 11 88 60")))
        assertEquals(listOf(Problem("P0401", "EGR too low", Sureness.PENDING)), problems(verdict(stored = null, pending = "47 01 04 01")))
    }

    @Test fun completeOnlyWhenNothingWasLostOrBrokenAndTheCountAgrees() {
        fun complete(s: CheckState) = (s as CheckState.Done).check.complete
        val one = "41 01 81 07 65 00"
        assertTrue(complete(verdict(light = one, stored = "43 01 04 01")))
        assertTrue("the maker's own codes are not counted", complete(verdict(light = one, stored = "43 01 04 01", makers = "58 02 04 01 60 11 88 60")))
        assertTrue("18 refused outright", complete(verdict(light = one, stored = "43 01 04 01", makers = "7F 18 11")))
        assertFalse("more are counted", complete(verdict(light = "41 01 82 07 65 00", stored = "43 01 04 01")))
        assertTrue("counting refused for good", complete(verdict(light = "7F 01 12", stored = "43 01 04 01")))
        assertFalse("nothing counted", complete(verdict(light = null, stored = "43 01 04 01")))
        assertFalse(complete(verdict(light = one, stored = "43 01 04 01", pending = null)))
        assertFalse(complete(verdict(light = one, stored = "43 01 04 01", makers = null)))
        assertFalse(complete(verdict(light = one, stored = "43 01 04 01", permanent = null)))
        assertFalse(complete(verdict(light = one, stored = "43 01 04 01", makers = "58 02 04 01 60")))
    }

    @Test fun givenUpBeforeTheEndOnlyWhatWasFoundIsTold() {
        val q = EngineQuestions()
        q.answered(answer(q.next()!!, "41 01 00 07 65 00"))
        q.answered(answer(q.next()!!, "43 00"))
        assertEquals(CheckState.NoAnswer, q.verdict(77, names))
        q.answered(answer(q.next()!!, "47 01 04 01"))
        assertEquals(CheckState.Done(EngineCheck(77, listOf(Problem("P0401", "EGR too low", Sureness.PENDING)), light = false)), q.verdict(77, names))
    }

    @Test fun eachCodeOnceStoredBeforePending() {
        val s = verdict(light = "41 01 81 07 65 00", stored = "43 01 04 01", pending = "47 02 02 99 04 01", permanent = "4A 01 04 01", makers = "58 02 04 01 40 11 88 60") as CheckState.Done
        assertEquals(
            listOf(
                Problem("P0401", "EGR too low", Sureness.STORED, permanent = true),
                Problem("P1188", null, Sureness.STORED),
                Problem("P0299", null, Sureness.PENDING),
            ),
            s.check.problems,
        )
        assertEquals(true, s.check.light)
        assertEquals(listOf("P0299"), s.check.pending.map { it.code })
    }

    @Test fun aPermanentCodeAloneIsStored() =
        assertEquals(listOf(Problem("P0401", "EGR too low", Sureness.STORED, permanent = true)), problems(verdict(permanent = "4A 01 04 01")))

    /** The questions asked, each answered by [reply]: null is silence. */
    private fun asked(reply: (Request, Int) -> Answer): List<Request> {
        val q = EngineQuestions()
        val asked = ArrayList<Request>()
        while (true) { val r = q.next() ?: return asked; asked += r; q.answered(reply(r, asked.count { it === r })) }
    }

    @Test fun aLostReplyIsAskedForOnceMore() {
        val (light, stored, pending, permanent, makers) = EngineQuestions.CODES
        val twice = listOf(light, light, stored, stored, pending, pending, permanent, permanent, makers, makers)
        assertEquals("silent throughout", twice, asked { r, _ -> answer(r, null) })
        assertEquals("never sent", twice, asked { r, _ -> Answer(r, Outcome.NOT_SENT, Answer.REFUSED_BY_BOARD, 0, ByteArray(0), 0) })
        assertEquals("lost once", twice, asked { r, n -> answer(r, if (n == 1) null else "%02X 00".format(r.service + 0x40)) })
    }

    /** Only "I do not do that" is an answer; busy, not now, or anything else leaves it unknown. */
    @Test fun onlyARefusalForGoodCountsAsRefused() {
        for (code in listOf("11", "12", "31")) {
            assertEquals(code, true, (verdict(permanent = "7F 0A $code", makers = "7F 18 $code") as CheckState.Done).check.complete)
        }
        for (code in listOf("10", "21", "22", "33", "7F")) {
            assertEquals(code, CheckState.NoAnswer, verdict(permanent = "7F 0A $code"))
            assertEquals(code, CheckState.NoAnswer, verdict(makers = "7F 18 $code"))
        }
    }

    @Test fun aRefusalForNowIsAskedOnceMore() {
        val (light, stored, pending, permanent, makers) = EngineQuestions.CODES
        assertEquals(
            listOf(light, light, stored, stored, pending, pending, permanent, permanent, makers, makers),
            asked { r, _ -> answer(r, "7F %02X 21".format(r.service)) },
        )
    }

    @Test fun aRefusalForGoodOrABrokenReplyIsNotAskedAgain() {
        assertEquals(EngineQuestions.CODES, asked { r, _ -> answer(r, "7F %02X 11".format(r.service)) })
        assertEquals(EngineQuestions.CODES, asked { r, _ -> answer(r, "%02X 02".format(r.service + 0x40), Outcome.CUT_SHORT) })
    }
}
