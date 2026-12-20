package dev.cardiag.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin

class SpeechEndTest {
    /** A cabin, much rumble and some hiss, and perhaps someone speaking four syllables a second. */
    private class Cabin {
        val ear = SpeechEnd()
        private val random = Random(1)
        private var low = 0.0
        private var at = 0

        /** Lets [ms] pass. Returns when the ear had heard enough, in ms from the beginning, or null if it had not. */
        fun pass(ms: Int, noise: Double, voice: Double = 0.0): Int? {
            val piece = ShortArray(320)
            repeat(ms / 20) {
                for (i in piece.indices) {
                    low = low * .98 + random.nextGaussian() * noise
                    val t = at++ / 16_000.0
                    val syllable = maxOf(0.0, sin(2 * PI * 4 * t))
                    val speech = voice * syllable * (sin(2 * PI * 180 * t) + sin(2 * PI * 720 * t) + .6 * sin(2 * PI * 1_900 * t))
                    piece[i] = (low * 3 + random.nextGaussian() * noise + speech).coerceIn(-32_768.0, 32_767.0).toInt().toShort()
                }
                if (ear.hear(piece, piece.size)) return at / 16
            }
            return null
        }
    }

    private val cabin = Cabin()
    private val ear get() = cabin.ear

    @Test fun endsTwoSecondsAfterTheLastWord() {
        for (noise in listOf(0.0, 5.0, 100.0)) {
            val cabin = Cabin()
            assertEquals(null, cabin.pass(500, noise))
            assertEquals("still speaking, noise $noise", null, cabin.pass(3_000, noise, voice = 1_500.0))
            val end = cabin.pass(4_000, noise)
            assertTrue("ended at $end, noise $noise", end != null && end in 5_200..5_800)
            assertTrue(cabin.ear.spoken)
        }
    }

    @Test fun aPauseForThoughtIsNotTheEnd() {
        assertEquals(null, cabin.pass(1_500, 100.0, 1_500.0))
        assertEquals(null, cabin.pass(1_500, 100.0))
        assertEquals(null, cabin.pass(1_500, 100.0, 1_500.0))
    }

    @Test fun someoneWhoSpeaksAtOnceIsHeard() {
        assertEquals(null, cabin.pass(2_000, 100.0, 1_500.0))
        assertTrue(ear.spoken)
    }

    @Test fun givesUpAfterSixSecondsOfOnlyCar() {
        assertEquals(6_000, cabin.pass(8_000, 200.0))
        assertFalse(ear.spoken)
    }

    /** A pothole or a door is loud but short. */
    @Test fun aKnockIsNotAWord() {
        cabin.pass(1_000, 50.0); cabin.pass(60, 4_000.0)
        assertEquals(6_000, cabin.pass(8_000, 50.0))
        assertFalse(ear.spoken)
    }

    /** The road gets louder and stays so: that is not someone who never stops. */
    @Test fun aLouderRoadDoesNotHoldItOpen() {
        cabin.pass(1_000, 30.0); cabin.pass(2_000, 30.0, 1_500.0)
        val end = cabin.pass(12_000, 120.0)
        assertTrue("$end", end != null && end < 11_000)
    }

    /** Some phones give pure silence while the microphone starts. It must not make the road sound like a voice. */
    @Test fun aSilentStartIsNotTheQuietestMoment() {
        cabin.pass(100, 0.0)
        assertEquals(6_000, cabin.pass(8_000, 200.0))
        assertFalse(ear.spoken)
    }
}
