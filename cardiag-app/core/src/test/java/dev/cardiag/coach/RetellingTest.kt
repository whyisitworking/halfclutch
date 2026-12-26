package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Test

class RetellingTest {
    private val said = mutableListOf<String>()
    private var stops = 0
    private var done: ((Boolean) -> Unit)? = null
    private val told = Retelling(object : CoachVoice {
        override fun say(text: String, chime: Chime?, done: (ok: Boolean) -> Unit) { said += text; this@RetellingTest.done = done }
        override fun stop() { stops++ }
    })
    private val remarks = listOf(1_000L to "one", 6_000L to "two", 7_000L to "three").map { (t, w) -> Remark(t, t - 500, Reason.ROLL, w) }

    private fun play(from: Long, to: Long, with: List<Remark> = remarks) { for (t in from..to step 16) told.follow(t, true, with) }

    @Test fun saysEachAtItsMomentOnceAndNeverTwoTogether() {
        play(0, 5_000); done!!(true)
        assertEquals(listOf("one"), said)
        play(5_016, 9_100); done!!(true); play(9_116, 9_500)
        assertEquals("the third waited too long for the second", listOf("one", "two"), said)
        assertEquals(0, stops)
    }

    @Test fun aPauseCutsIt() {
        play(0, 1_100); told.follow(1_100, false, remarks)
        assertEquals(1, stops)
        told.follow(1_100, false, remarks)
        assertEquals("once", 1, stops)
    }

    @Test fun aJumpSaysNothingOfWhatItPassed() {
        play(0, 500); told.follow(6_500, true, remarks)
        assertEquals(emptyList<String>(), said)
        play(6_516, 7_100)
        assertEquals(listOf("three"), said)
        told.follow(200, true, remarks)
        assertEquals("a jump back cuts it", 1, stops)
        play(216, 1_100)
        assertEquals("heard again, as often as it is played", listOf("three", "one"), said)
    }

    @Test fun turnedOffItIsStillAndCuts() {
        play(0, 1_100); play(1_116, 9_000, emptyList())
        assertEquals(listOf("one"), said); assertEquals(1, stops)
    }

    @Test fun aLateEndingOfACutPhraseDoesNotFreeTheNext() {
        play(0, 1_100); val late = done!!
        told.follow(5_900, true, remarks); play(5_916, 6_100)
        late(false)
        play(6_116, 7_100)
        assertEquals(listOf("one", "two"), said)
    }

    @Test fun oneThatWaitedALittleIsStillSaid() {
        play(5_900, 7_800); done!!(true); play(7_816, 7_900)
        assertEquals(listOf("two", "three"), said)
        done!!(true); play(7_916, 9_000)
        assertEquals("once", 2, said.size)
    }

    @Test fun oneThatWaitsIsForgottenWithAPause() {
        play(5_900, 7_100); told.follow(7_100, false, remarks); play(7_116, 7_500)
        assertEquals(listOf("two"), said)
    }
}
