package dev.cardiag.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GearsTest {
    @Test fun theGearIsToldFromEngineAndRoadSpeed() {
        assertEquals(1, Gears.of(2_000f, 16f, false))
        assertEquals(2, Gears.of(2_000f, 30f, false))
        assertEquals(3, Gears.of(2_000f, 51f, false))
        assertEquals(4, Gears.of(2_000f, 73f, false))
    }

    /** No drive has been recorded above 4th yet: it says so instead of guessing. */
    @Test fun aboveFourthIsNotKnown() = assertNull(Gears.of(2_000f, 100f, false))

    @Test fun neutralOnlyStandingWithTheEngineRunning() {
        assertEquals(0, Gears.of(800f, 0f, false))
        assertNull("the engine is off", Gears.of(0f, 0f, false))
        assertNull("creeping may be 1st or neutral", Gears.of(1_000f, 5f, false))
    }

    @Test fun withTheClutchDownNothingIsKnown() {
        assertNull(Gears.of(2_000f, 30f, true))
        assertNull(Gears.of(800f, 0f, true))
    }

    @Test fun whatIsMissingLeavesItUnknown() {
        assertNull(Gears.of(null, 30f, false))
        assertNull(Gears.of(2_000f, null, false))
        assertNull(Gears.of(2_000f, 30f, null))
    }
}
