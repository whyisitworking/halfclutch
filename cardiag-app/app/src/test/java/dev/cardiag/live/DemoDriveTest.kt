package dev.cardiag.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoDriveTest {
    private val demo = DemoDrive()

    @Test fun matchesTheApprovedScript() {
        val hill = demo.at(40f)
        assertTrue("${hill.engineRpm}", hill.engineRpm!! in 2400f..2460f)
        assertTrue(hill.load!! > .9f)
        assertEquals(0f, hill.egr!!, 0f)
        assertTrue("${hill.railBar}", hill.railBar!! in 1150..1190)
        assertEquals(89, hill.coolantC)
        assertFalse(hill.likelySpeed)
    }

    @Test fun startsWithTheEngineOff() {
        assertEquals(0f, demo.at(0f).engineRpm!!, 0f)
        assertEquals(0, demo.at(0f).railBar)
    }

    @Test fun startsAgainAfterTheEnd() = assertEquals(demo.at(5f).engineRpm!!, demo.at(5f + demo.lengthSeconds).engineRpm!!, .5f)
}
