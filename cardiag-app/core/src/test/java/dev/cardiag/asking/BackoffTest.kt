package dev.cardiag.asking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackoffTest {
    private var t = 0L
    private val b = Backoff { t }

    @Test fun asksToBeginWith() {
        assertTrue(b.asking)
        assertNull(b.why)
        assertFalse(b.offByFault)
    }

    @Test fun tenMissesInARowPauseForAMinute() {
        repeat(9) { b.missed() }
        assertTrue(b.asking)
        b.missed()
        assertFalse(b.asking)
        assertEquals("paused: no replies", b.why)
        t += 59_999
        assertFalse(b.asking)
        t += 1
        assertTrue(b.asking)
        assertNull(b.why)
    }

    @Test fun anAnswerStartsTheCountAgain() {
        repeat(9) { b.missed() }
        b.answered()
        repeat(9) { b.missed() }
        assertTrue(b.asking)
    }

    @Test fun missesWhilePausedDoNotCount() {
        repeat(10) { b.missed() }
        repeat(30) { b.missed() }
        t += 60_000
        assertTrue(b.asking)
        repeat(9) { b.missed() }
        assertTrue(b.asking)
    }

    @Test fun theThirdPauseIsTheEndOfAskingForTheDrive() {
        repeat(2) {
            repeat(10) { b.missed() }
            assertFalse(b.asking)
            t += 60_000
            assertTrue(b.asking)
        }
        repeat(10) { b.missed() }
        assertFalse(b.asking)
        assertEquals("no replies", b.why)
        t += 3_600_000
        assertFalse(b.asking)
        assertFalse("not a fault", b.offByFault)
    }

    @Test fun aFaultWithTheBusAliveEndsAskingForTheDrive() {
        b.fault(busAlive = true, engineStarting = false)
        assertFalse(b.asking)
        assertEquals("board fault", b.why)
        assertTrue(b.offByFault)
        t += 3_600_000
        assertFalse(b.asking)
    }

    @Test fun aFaultAroundKeyOffOrCrankingIsNotCounted() {
        b.fault(busAlive = false, engineStarting = false)
        assertTrue(b.asking)
        b.fault(busAlive = true, engineStarting = true)
        assertTrue(b.asking)
        assertFalse(b.offByFault)
        assertNull(b.why)
    }

    @Test fun aFaultAfterAskingWentOffChangesNothing() {
        repeat(3) { repeat(10) { b.missed() }; t += 60_000 }
        b.fault(busAlive = true, engineStarting = false)
        assertEquals("no replies", b.why)
        assertFalse("already off, and not by a fault", b.offByFault)
    }
}
