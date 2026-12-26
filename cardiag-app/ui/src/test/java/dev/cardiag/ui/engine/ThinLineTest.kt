package dev.cardiag.ui.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinLineTest {
    /** As the page draws it, 84 dp high: idling low, and nothing leaves the line's room. */
    @Test fun theHeightOfAnEngineSpeed() {
        assertEquals(64f, thinLineY(600f, 84f), .01f)
        assertEquals("room for the dots over it", 18f, thinLineY(3_000f, 84f), .01f)
        assertEquals("a stopped engine", 64f, thinLineY(0f, 84f), .01f)
        assertEquals("past the top", 18f, thinLineY(6_000f, 84f), .01f)
        assertTrue(thinLineY(780f, 84f) in 58f..62f)
        assertEquals("a small phone's", 40f, thinLineY(600f, 60f), .01f)
        assertTrue("squeezed, it still rises and stays inside", thinLineY(600f, 24f) in 14f..24f && thinLineY(3_000f, 24f) in 4f..10f)
    }

    /** Spikes go, and what lasts stays where it was. */
    @Test fun aPastDrivesLineIsEvened() {
        val rpm = FloatArray(230) { if (it == 50) 2_800f else if (it < 150) 800f else 2_000f }
        val even = evened(rpm)
        assertEquals("a spike is spread over 2 %", 1_200f, even[50], .1f)
        assertEquals(listOf(800f, 800f, 2_000f, 2_000f), listOf(0, 100, 200, 229).map { even[it] })
    }
}
