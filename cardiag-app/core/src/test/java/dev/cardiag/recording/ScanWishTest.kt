package dev.cardiag.recording

import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a press of New scan session or Continue starts a scan (D49 ruling W, D54). */
class ScanWishTest {
    /** D54: only a tap starts or continues a scan; a paused or done scan waits for it. */
    @Test fun onlyATapStartsAScan() {
        for (status in listOf(ScanStatus.Paused(PauseWhy.USER), ScanStatus.Paused(PauseWhy.MOVING), ScanStatus.Done, null)) {
            val s = ScanState(status = status, canStart = true)
            assertEquals("$status", ScanWish.Step(wanted = false, start = false), ScanWish.step(s, wanted = false))
            assertTrue("a tap starts it", ScanWish.step(s, wanted = true).start)
        }
        assertFalse("a scan running is not asked for again", ScanWish.step(ScanState(running = true, canStart = true), true).start)
    }

    /** A press waits while the car is being got to know, and then starts the scan. */
    @Test fun theWishOutlivesListening() {
        var wanted = true
        for (why in listOf(ScanRefusal.LISTENING, ScanRefusal.READING_SPEED, null)) {
            val step = ScanWish.step(ScanState(why = why), wanted)
            assertEquals(false, step.start); wanted = step.wanted
        }
        assertTrue(wanted)
        assertTrue(ScanWish.step(ScanState(canStart = true), wanted).start)
    }

    /** Ruling W: a moving car drops the press, so the first check is not sent at the next red light. */
    @Test fun aMovingCarDropsTheWish() {
        val drops = listOf(ScanRefusal.MOVING, ScanRefusal.NO_BOARD, ScanRefusal.BOARD_TOO_OLD, ScanRefusal.NOT_PARKED, ScanRefusal.CAR_SILENT, ScanRefusal.NOWHERE_TO_KEEP)
        for (why in drops) {
            val step = ScanWish.step(ScanState(why = why), wanted = true)
            assertEquals("$why", ScanWish.Step(wanted = false, start = false), step)
            assertFalse("the car stopped: nothing until a tap", ScanWish.step(ScanState(canStart = true), step.wanted).start)
        }
    }

    @Test fun anotherCarsQuestionsKeepTheWish() =
        assertEquals(ScanWish.Step(wanted = true, start = false), ScanWish.step(ScanState(canStart = true, needsAnswers = true), true))
}
