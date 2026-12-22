package dev.cardiag.recording

import dev.cardiag.asking.ScanProgress
import dev.cardiag.scan.CheckFail
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every change to [ScanState], one event at a time, as [ScanRun] and the [ScanClerk] send them. */
class ScanStateTest {
    private val progress = ScanProgress(step = 1, sweepAsked = 3, sweepTotal = 10)

    /** A scan that ran a while and paused: numbers, an id, a first check and a progress shown. */
    private val stopped = ScanState(
        canStart = true, engine = ScanEngine.OFF, asked = 12, total = 40, modules = 3, answers = 9, status = ScanStatus.Paused(PauseWhy.USER),
        firstCheck = FirstCheck.Passed, id = "s1", progress = progress, secondsLeft = null, needsAnswers = true, why = ScanRefusal.ENGINE_OFF,
    )

    @Test fun aNewSessionClearsTheLastScansNumbers() {
        val s = stopped.after(ScanEvent.Pressed(ScanEngine.RUNNING, longSweep = false, continuing = false))
        // the estimate of all the questions, and the status, stay until the scan begins
        assertEquals(ScanState(running = true, engine = ScanEngine.RUNNING, total = 40, status = stopped.status), s)
    }

    @Test fun continueKeepsThem() {
        val s = stopped.copy(secondsLeft = 30).after(ScanEvent.Pressed(ScanEngine.RUNNING, longSweep = true, continuing = true))
        assertEquals(
            stopped.copy(running = true, engine = ScanEngine.RUNNING, canStart = false, why = null, needsAnswers = false, longSweep = true, secondsLeft = null),
            s,
        )
    }

    @Test fun refusalsAndQuestions() {
        assertEquals(stopped.copy(canStart = false, why = ScanRefusal.MOVING), stopped.after(ScanEvent.Refused(ScanRefusal.MOVING)))
        // the press's own answers refuse it: whether a scan may be started is not touched
        assertEquals(stopped.copy(why = ScanRefusal.NOT_PARKED), stopped.after(ScanEvent.Declined(ScanRefusal.NOT_PARKED)))
        assertEquals(ScanState(needsAnswers = true), ScanState().after(ScanEvent.NeedsAnswers))
    }

    @Test fun theClerksOtherCarEndsRunning() {
        val running = stopped.after(ScanEvent.Pressed(ScanEngine.OFF, longSweep = false, continuing = true))
        val s = running.after(ScanEvent.OtherCar)
        assertFalse(s.running)
        assertEquals(ScanRefusal.OTHER_CAR, s.why)
        assertEquals(running.copy(running = false, why = ScanRefusal.OTHER_CAR), s)
    }

    @Test fun storagePauses() {
        val running = ScanState(running = true, status = ScanStatus.Running, id = "s1")
        assertEquals(
            running.copy(running = false, status = ScanStatus.Paused(PauseWhy.STORAGE)),
            running.after(ScanEvent.ClerkPaused(PauseWhy.STORAGE)),
        )
    }

    @Test fun openIsClearedOnClose() {
        val open = ScanState().after(ScanEvent.Opened("s2"))
        assertEquals("s2", open.open)
        assertNull(open.after(ScanEvent.Closed).open)
    }

    @Test fun availabilityNeverTouchesARunningScan() {
        val running = ScanState(running = true, status = ScanStatus.Running, engine = ScanEngine.OFF)
        assertSame(running, running.after(ScanEvent.Availability(null, parkRefused = false, unknownCar = true, engine = ScanEngine.RUNNING)))
    }

    @Test fun availabilityWhenStopped() {
        val idle = ScanState(why = ScanRefusal.ENGINE_OFF, engine = ScanEngine.OFF)
        // free to start: a refusal from the last press stays only if it was ENGINE_OFF or OTHER_CAR
        assertEquals(idle.copy(canStart = true, engine = ScanEngine.RUNNING), idle.after(ScanEvent.Availability(null, false, false, ScanEngine.RUNNING)))
        assertEquals(idle.copy(canStart = true, why = null), idle.copy(why = ScanRefusal.MOVING).after(ScanEvent.Availability(null, false, false, null)))
        // a refused "parked?" is shown until the next press
        assertEquals(ScanRefusal.NOT_PARKED, idle.after(ScanEvent.Availability(null, true, false, null)).why)
        // a car the app does not know: its questions first, and no engine shown
        assertEquals(idle.copy(canStart = true, needsAnswers = true, engine = null), idle.after(ScanEvent.Availability(null, false, true, null)))
        assertEquals(idle.copy(canStart = false, why = ScanRefusal.MOVING), idle.after(ScanEvent.Availability(ScanRefusal.MOVING, true, true, ScanEngine.OFF)))
    }

    @Test fun beganProgressPausedAndDone() {
        val pressed = stopped.after(ScanEvent.Pressed(ScanEngine.OFF, longSweep = false, continuing = true))
        val began = pressed.after(ScanEvent.Began(ScanEngine.OFF, FirstCheck.Passed, "s1", verifying = true))
        assertEquals(pressed.copy(status = ScanStatus.Running, firstCheck = FirstCheck.Passed, id = "s1", verifying = true), began)
        val verified = began.after(ScanEvent.Verified)
        assertFalse(verified.verifying)
        val more = progress.copy(sweepAsked = 5)
        val going = verified.after(ScanEvent.Progress(asked = 14, total = 41, modules = 3, answers = 10, progress = more, secondsLeft = 20))
        assertEquals(verified.copy(asked = 14, total = 41, answers = 10, progress = more, secondsLeft = 20), going)
        val paused = going.after(ScanEvent.Paused(PauseWhy.MOVING, null, progress))
        assertEquals(going.copy(running = false, status = ScanStatus.Paused(PauseWhy.MOVING), verifying = false, secondsLeft = null, progress = progress), paused)
        assertEquals("s9", going.after(ScanEvent.Paused(PauseWhy.MOVING, "s9", progress)).id)
        val done = going.after(ScanEvent.Done(asked = 40, modules = 4, answers = 30, failed = null, progress = more))
        assertEquals(
            going.copy(running = false, status = ScanStatus.Done, asked = 40, total = 40, modules = 4, answers = 30, progress = more, verifying = false, secondsLeft = null),
            done,
        )
        val failed = FirstCheck.Failed(CheckFail.NO_REPLY)
        assertEquals(failed, going.after(ScanEvent.Done(1, 0, 0, failed, progress)).firstCheck)
        assertEquals(FirstCheck.Passed, going.copy(firstCheck = null).after(ScanEvent.FirstCheckPassed).firstCheck)
    }

    @Test fun theBoardGoing() {
        val paused = ScanState(status = ScanStatus.Paused(PauseWhy.SILENT), canStart = true, needsAnswers = true)
        assertEquals(ScanStatus.Paused(PauseWhy.PULLED_OUT), paused.after(ScanEvent.Repaused(PauseWhy.PULLED_OUT)).status)
        assertEquals(paused.copy(canStart = false, why = ScanRefusal.NO_BOARD, needsAnswers = false), paused.after(ScanEvent.Detached))
    }

    /** The clerk opens and closes files on its own thread while the reader shows progress: either order ends the same. */
    @Test fun eventsFromTwoThreadsInEitherOrder() {
        val running = ScanState(running = true, status = ScanStatus.Running)
        val progressShown = ScanEvent.Progress(asked = 2, total = 10, modules = 1, answers = 1, progress = progress, secondsLeft = 5)
        for (clerk in listOf(ScanEvent.Opened("s1"), ScanEvent.Closed)) {
            assertEquals(running.after(clerk).after(progressShown), running.after(progressShown).after(clerk))
        }
        val paused = ScanEvent.Paused(PauseWhy.USER, "s1", progress)
        assertEquals(running.after(ScanEvent.Closed).after(paused), running.after(paused).after(ScanEvent.Closed))
        // storage failing as the reader pauses: not running either way, and the last word is the status shown
        val storage = ScanEvent.ClerkPaused(PauseWhy.STORAGE)
        assertFalse(running.after(storage).after(paused).running)
        assertFalse(running.after(paused).after(storage).running)
        // a running scan keeps its look whenever availability is checked
        val available = ScanEvent.Availability(null, false, false, ScanEngine.OFF)
        val started = ScanState().after(ScanEvent.Pressed(ScanEngine.OFF, longSweep = false, continuing = false))
        assertEquals(started, started.after(available))
        assertTrue(ScanState().after(available).after(ScanEvent.Pressed(ScanEngine.OFF, false, false)).running)
    }

    @Test fun oneWriter() {
        val states = ScanStates()
        assertEquals(ScanState(why = ScanRefusal.NO_BOARD), states.value)
        states.send(ScanEvent.Opened("s3"))
        assertEquals("s3", states.flow.value.open)
    }
}
