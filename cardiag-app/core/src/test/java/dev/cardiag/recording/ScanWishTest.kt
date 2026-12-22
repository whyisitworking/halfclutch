package dev.cardiag.recording

import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private data class Started(val parked: Boolean?, val engineRunning: Boolean?, val scan: String?, val longSweep: Boolean)
    private var now = ScanState(why = ScanRefusal.LISTENING)
    private val started = mutableListOf<Started>()
    private var clock = 1_000L
    private val press = ScanPress({ now }, { clock }) { p, e, scan, long -> started += Started(p, e, scan, long) }

    /**
     * The press lives outside the screen and is met once: a screen made again (picture-in-picture, a turn of the phone)
     * and the states after the scan began never start a second scan without another tap.
     */
    @Test fun aPressStartsOneScanOnly() {
        press.press(null)
        assertEquals("the car is still being got to know", emptyList<Started>(), started)
        assertEquals(ScanPress.Wish(null, longSweep = false), press.wish.value)
        now = ScanState(canStart = true); press.step(now)
        assertEquals(listOf(Started(null, null, null, false)), started)
        assertNull("met, so let go", press.wish.value)
        // the screen is made again, and the scan stops and may start again
        press.step(ScanState(canStart = true))
        press.step(ScanState(status = ScanStatus.Paused(PauseWhy.USER), canStart = true))
        assertEquals(1, started.size)
    }

    @Test fun aPressThatCanStartStartsAtOnce() {
        now = ScanState(canStart = true)
        press.press("s1", longSweep = true)
        assertEquals(listOf(Started(null, null, "s1", true)), started)
        assertNull(press.wish.value)
    }

    @Test fun aMovingCarDropsThePress() {
        press.press("s1")
        press.step(ScanState(why = ScanRefusal.MOVING))
        assertNull(press.wish.value)
        press.step(ScanState(canStart = true))
        assertEquals(emptyList<Started>(), started)
    }

    /** Another car: the press waits for its two answers, and they start it, once. */
    @Test fun answersMeetThePress() {
        now = ScanState(canStart = true, needsAnswers = true)
        press.press(null)
        assertEquals(emptyList<Started>(), started)
        press.answer(parked = true, engineRunning = false)
        press.answer(parked = true, engineRunning = false)
        assertEquals(listOf(Started(true, false, null, false)), started)
    }

    @Test fun answersWithoutAPressStartNothing() {
        press.answer(parked = true, engineRunning = true)
        assertEquals(emptyList<Started>(), started)
    }

    /** A press left waiting (the user went Home while the car was being got to know) is dropped 15 s after the tap. */
    @Test fun aPressWaitsFifteenSecondsAtMost() {
        press.press(null)
        clock += 15_000
        press.step(ScanState(why = ScanRefusal.READING_SPEED))
        assertEquals(ScanPress.Wish(null, longSweep = false), press.wish.value)
        clock += 1
        press.step(ScanState(canStart = true))
        assertEquals(emptyList<Started>(), started)
        assertNull(press.wish.value)
    }

    @Test fun theQuestionsOfAnUnknownCarWaitOnTheUser() {
        press.press(null)
        clock += 60_000
        press.step(ScanState(canStart = true, needsAnswers = true))
        assertEquals(ScanPress.Wish(null, longSweep = false), press.wish.value)
        press.answer(parked = true, engineRunning = false)
        assertEquals(1, started.size)
    }

    @Test fun leavingDropsThePress() {
        press.press(null); press.drop()
        press.step(ScanState(canStart = true))
        assertEquals(emptyList<Started>(), started)
    }
}
