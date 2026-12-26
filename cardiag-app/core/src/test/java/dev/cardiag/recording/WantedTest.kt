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
        assertEquals(false, Wanted.coachClock(RecorderState(link = Link.CONNECTING), CoachState()))
    }

    @Test fun motionIsWatchedWhileRecording() {
        assertEquals(true, Wanted.motion(none.copy(recording = true)))
        assertEquals(true, Wanted.motion(listening.copy(recording = true, demo = true)))
    }

    /** In every mode: passive, it takes notes. */
    @Test fun motionIsWatchedForTheCoachWithTheCarThere() {
        assertEquals(true, Wanted.motion(listening))
        assertEquals(true, Wanted.motion(silent))
        assertEquals("not the sample", false, Wanted.motion(listening.copy(demo = true)))
        assertEquals("not without the car", false, Wanted.motion(none))
    }

    @Test fun theServiceRunsForARealRecordingOrAScanOfTheCar() {
        assertEquals(true, Wanted.service(none.copy(recording = true), ScanState(), waiting = false))
        assertEquals("a sample records only while the app is open", false, Wanted.service(none.copy(recording = true, demoDrive = true), ScanState(), waiting = false))
        assertEquals(true, Wanted.service(listening, ScanState(running = true), waiting = false))
        assertEquals(false, Wanted.service(listening.copy(demo = true), ScanState(running = true), waiting = false))
        assertEquals(false, Wanted.service(listening, ScanState(), waiting = false))
        assertEquals("a drive is waited for", true, Wanted.service(silent.copy(auto = true), ScanState(), waiting = true))
    }
}
