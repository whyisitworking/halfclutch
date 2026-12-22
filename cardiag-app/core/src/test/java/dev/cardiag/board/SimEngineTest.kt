package dev.cardiag.board

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.check.CheckState
import dev.cardiag.check.CodeNames
import dev.cardiag.check.EngineQuestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SimEngineTest {
    private fun check(engine: SimEngine): CheckState {
        val q = EngineQuestions()
        while (true) {
            val r = q.next() ?: break
            val b = engine.reply(r.payload.map { it.toInt() and 0xFF })!!.map { it.toByte() }.toByteArray()
            val how = if (b.isEmpty()) Outcome.NO_REPLY else if (b[0] == 0x7F.toByte()) Outcome.REFUSED else Outcome.ANSWERED
            q.answered(Answer(r, how, if (how == Outcome.REFUSED) b[2].toInt() else null, b.size, b, 0))
        }
        return q.verdict(1, CodeNames(emptyMap()))
    }

    @Test fun healthyUnlessTold() = assertEquals(emptyList<Any>(), (check(SimEngine()) as CheckState.Done).check.problems)

    @Test fun keepsTheProblemsItIsGiven() {
        val c = (check(SimEngine(listOf("P0401", "P1188"))) as CheckState.Done).check
        assertEquals(listOf("P0401", "P1188"), c.stored.map { it.code })
        assertEquals(true, c.light)
    }

    @Test fun silentSaysNothingAboutProblems() = assertEquals(CheckState.NoAnswer, check(SimEngine(silent = true)))

    @Test fun answersNothingElse() = assertNull(SimEngine().reply(listOf(0x21, 0x01)))

    @Test fun refusesWhatIsNotACode() { assertThrows(IllegalArgumentException::class.java) { SimEngine(listOf("P04")) } }
}
