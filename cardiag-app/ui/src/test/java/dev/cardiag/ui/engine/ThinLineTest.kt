package dev.cardiag.ui.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinLineTest {
    /** As the page draws it, 84 dp high: idling low, and nothing leaves the line's room. */
    @Test fun theHeightOfAnEngineSpeed() {
        assertEquals(74f, thinLineY(500f, 84f), 0f)
        assertEquals(20f, thinLineY(3_700f, 84f), 0f)
        assertEquals("a stopped engine", 74f, thinLineY(0f, 84f), 0f)
        assertEquals("past the top", 20f, thinLineY(6_000f, 84f), 0f)
        assertTrue(thinLineY(780f, 84f) in 68f..72f)
        assertEquals("a small phone's", 50f to 20f, thinLineY(500f, 60f) to thinLineY(3_700f, 60f))
        assertTrue("squeezed, it still rises and stays inside", thinLineY(500f, 24f) in 14f..24f && thinLineY(3_700f, 24f) in 4f..10f)
    }
}
