package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectorPartsTest {
    @Test fun holdTracksHowLongAConditionHolds() {
        val h = Hold()
        assertNull(h.track(0, false))
        assertEquals(0L, h.track(100, true))
        assertEquals(250L, h.track(350, true))
        assertNull(h.track(400, false))
        assertEquals(0L, h.track(500, true)) // starts over
    }

    @Test fun holdIsHeldOnceAndWaitsForReady() {
        val h = Hold()
        assertFalse(h.held(0, true, 1_000))
        assertFalse(h.held(999, true, 1_000))
        assertFalse(h.held(1_000, true, 1_000, ready = false))
        assertTrue(h.held(1_100, true, 1_000))
        assertFalse(h.held(1_200, true, 1_000))
        h.rearm()
        assertTrue(h.held(1_300, true, 1_000))
    }

    @Test fun holdClearKeepsToldButResetForgetsIt() {
        val h = Hold()
        assertTrue(h.held(0, true, 0))
        h.clear()
        assertEquals(0L, h.track(500, true)) // the run began again
        assertFalse(h.held(600, true, 0)) // still told
        h.reset()
        assertTrue(h.held(700, true, 0))
    }

    @Test fun holdClaimUsesAGivenDuration() {
        val h = Hold()
        assertFalse(h.claim(99, 100))
        assertFalse(h.claim(100, 100, ready = false))
        assertTrue(h.claim(100, 100))
        assertFalse(h.claim(500, 100))
    }

    @Test fun edgeReportsOnlyChanges() {
        val e = Edge()
        assertNull(e.update(true)) // nothing before it
        assertNull(e.update(true))
        assertEquals(false, e.update(false))
        assertNull(e.update(false))
        assertEquals(true, e.update(true))
    }

    @Test fun edgeClearForgetsTheEarlierValue() {
        val e = Edge()
        e.update(true)
        e.clear()
        assertNull(e.update(false))
        assertEquals(true, e.update(true))
    }
}
