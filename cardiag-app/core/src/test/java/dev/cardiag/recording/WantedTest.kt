package dev.cardiag.recording

import dev.cardiag.coach.CoachState
import org.junit.Assert.assertEquals
import org.junit.Test

class WantedTest {
    private val listening = RecorderState(link = Link.LISTENING)
    private val silent = RecorderState(link = Link.SILENT)
    private val none = RecorderState()

    @Test fun theCoachTicksWhileABoardIsThereOrItsDriveHasNotEnded() {
        assertEquals(true, Wanted.coachClock(listening, CoachState()))
        assertEquals(true, Wanted.coachClock(silent, CoachState()))
        assertEquals("a cable pulled out is only silence to it", true, Wanted.coachClock(none, CoachState(driving = true)))
        assertEquals(false, Wanted.coachClock(none, CoachState()))
        assertEquals(false, Wanted.coachClock(RecorderState(link = Link.CONNECTING), CoachState(on = true)))
    }

    @Test fun motionIsWatchedWhileRecording() {
        assertEquals(true, Wanted.motion(none.copy(recording = true), CoachState()))
        assertEquals(true, Wanted.motion(listening.copy(recording = true, demo = true), CoachState()))
    }

    @Test fun motionIsWatchedForTheCoachOrALessonWithTheCarThere() {
        assertEquals(true, Wanted.motion(listening, CoachState(on = true)))
        assertEquals(true, Wanted.motion(silent, CoachState(lessonId = "throttle")))
        assertEquals("not the sample", false, Wanted.motion(listening.copy(demo = true), CoachState(on = true)))
        assertEquals("not without the car", false, Wanted.motion(none, CoachState(on = true, lessonId = "throttle")))
        assertEquals("not for nothing", false, Wanted.motion(listening, CoachState()))
    }

    @Test fun theServiceRunsForARealRecordingOrAScanOfTheCar() {
        assertEquals(true, Wanted.service(none.copy(recording = true), ScanState()))
        assertEquals("a sample records only while the app is open", false, Wanted.service(none.copy(recording = true, demoDrive = true), ScanState()))
        assertEquals(true, Wanted.service(listening, ScanState(running = true)))
        assertEquals(false, Wanted.service(listening.copy(demo = true), ScanState(running = true)))
        assertEquals(false, Wanted.service(listening, ScanState()))
    }
}
