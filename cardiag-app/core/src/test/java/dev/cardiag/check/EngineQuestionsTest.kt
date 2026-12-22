package dev.cardiag.check

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineQuestionsTest {
    private var t = 0L
    private val names = CodeNames(mapOf("P0401" to "EGR too low"))

    private fun answer(r: Request, reply: String?, outcome: Outcome = Outcome.ANSWERED): Answer {
        if (reply == null) return Answer(r, Outcome.NO_REPLY, null, 0, ByteArray(0), t)
        val b = reply.split(" ").map { it.toInt(16).toByte() }.toByteArray()
        return if (b[0] == 0x7F.toByte()) Answer(r, Outcome.REFUSED, b[2].toInt(), b.size, b, t) else Answer(r, outcome, null, b.size, b, t)
    }

    /** What the answers to 01 01, 03, 07, 0A and 18 come to; null is silence, 7F a refusal. */
    private fun verdict(light: String? = "41 01 00 07 65 00", stored: String? = "43 00", pending: String? = "47 00", permanent: String? = "7F 0A 11", makers: String? = "58 00"): CheckState {
        val q = EngineQuestions(asksSpeed = false) { t }
        for (reply in listOf(light, stored, pending, permanent, makers)) q.answered(answer(q.next()!!, reply))
        assertTrue(q.done)
        assertNull(q.next())
        return q.verdict(77, names)
    }

    private fun problems(s: CheckState) = (s as CheckState.Done).check.problems

    @Test fun asksTheEngineTheFiveQuestionsOnce() {
        val sent = EngineQuestions.CODES.map { it.slcan() }
        assertEquals(listOf("t7E080201010000000000", "t7E080103000000000000", "t7E080107000000000000", "t7E08010A000000000000", "t7E08041800FF00000000"), sent)
        assertEquals("t7E0802010D0000000000", EngineQuestions.SPEED.slcan())
    }

    /** The scan of 2026-12-22 (docs/TIMELINE.md): 03 and 07 empty, 18 00 FF 00 a count of 0. */
    @Test fun theCarsOwnAnswersAreNoProblems() =
        assertEquals(CheckState.Done(EngineCheck(77, emptyList(), light = false)), verdict())

    @Test fun noProblemsNeedsBothListsInFull() {
        assertEquals(CheckState.NoAnswer, verdict(stored = null))
        assertEquals(CheckState.NoAnswer, verdict(pending = null))
        assertEquals(CheckState.NoAnswer, verdict(pending = "7F 07 11"))
        assertEquals(CheckState.NoAnswer, verdict(stored = "43 02"))
        assertEquals(CheckState.NoAnswer, verdict(null, null, null, null, null))
        // the others may be silent or refused
        assertEquals(CheckState.Done(EngineCheck(77, emptyList(), light = null)), verdict(light = null, permanent = null, makers = "7F 18 11"))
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

    private fun EngineQuestions.speed(reply: String?) { assertSame(EngineQuestions.SPEED, next()); answered(answer(EngineQuestions.SPEED, reply)) }

    @Test fun anotherCarsSpeedIsAskedUntilItHasStoodStillAndBeforeEachQuestion() {
        val q = EngineQuestions(asksSpeed = true) { t }
        q.speed("41 0D 00")
        assertNull("waits", q.next())
        assertFalse(q.parked)
        t += EngineQuestions.STANDSTILL_MS
        for (code in EngineQuestions.CODES) {
            q.speed("41 0D 00")
            assertTrue(q.parked)
            assertSame(code, q.next())
            q.answered(answer(code, null))
        }
        assertTrue(q.done)
    }

    @Test fun anotherCarThatMovesOrDoesNotSayIsAskedNothingElse() {
        for ((reply, why) in listOf("41 0D 01" to EngineQuestions.Stop.MOVING, "41 0D FF" to EngineQuestions.Stop.MOVING, null to EngineQuestions.Stop.SPEED_UNREAD, "7F 01 12" to EngineQuestions.Stop.SPEED_UNREAD)) {
            val q = EngineQuestions(asksSpeed = true) { t }
            q.speed(reply)
            assertEquals(why, q.stop)
            assertNull(q.next())
        }
    }
}
