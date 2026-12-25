package dev.cardiag.ui

import dev.cardiag.live.LiveSnapshot
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.words.Hearing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.cardiag.ui.engine.EngineMotion

class LiveTextTest {
    @Test fun theBarSaysWhatWasDoneOnceItIs() {
        val before = Kept(marks = 1, words = 1, wordsLost = 0, Hearing())
        fun ended(problem: Hearing.Problem?) = Hearing(endings = 1, problem = problem)
        assertEquals(null, notice(before, before))
        assertEquals("Moment saved", notice(before, before.copy(marks = 2)))
        assertEquals("the mark is saved before the words", "Moment saved", notice(before, before.copy(marks = 2, hearing = Hearing(listening = true))))
        assertEquals("Words saved", notice(before, before.copy(words = 2, hearing = ended(null))))
        assertEquals("Words not saved", notice(before, before.copy(wordsLost = 1, hearing = ended(null))))
        assertEquals("Nothing heard", notice(before, before.copy(hearing = ended(Hearing.Problem.NOTHING_HEARD))))
        assertEquals("a new drive counts from nothing", null, notice(before, Kept(0, 0, 0, Hearing())))
    }

    /** Refused at once, the screen sees the mark and the refusal together, and the next refusal looks like the last. */
    @Test fun aRefusedMicrophoneIsSaidEveryTime() {
        val first = Kept(marks = 1, words = 0, wordsLost = 0, Hearing(endings = 1, problem = Hearing.Problem.NO_MICROPHONE))
        assertEquals("Microphone is off", notice(Kept(0, 0, 0, Hearing()), first))
        assertEquals("Microphone is off", notice(first, first.copy(marks = 2, hearing = first.hearing.copy(endings = 2))))
        assertEquals("but not for a plain mark after it", "Moment saved", notice(first, first.copy(marks = 2)))
    }

    private fun car(rpm: Float = 1_452f, speed: Float = 38f, effort: Float = .12f) = LiveSnapshot(true, 1073, 17, 0, rpm, speed, effort, 88.5f)
    private fun does(s: LiveSnapshot, heat: Float = EngineMotion.heat(s.effort ?: 0f)) = doing(s, heat)
    private val recording = RecorderState(link = Link.LISTENING, recording = true, sinceMs = 10_000)
    private val paused = recording.copy(link = Link.NONE, paused = true)

    @Test fun whatTheEngineIsDoing() {
        assertEquals("The ignition is on and the engine is off.", does(car(rpm = 0f, speed = 0f)))
        assertEquals("Idling, steady.", does(car(rpm = 780f, speed = 0f)))
        assertEquals("Cruising.", does(car()))
        assertEquals("Pulling.", does(car(effort = .3f)))
        assertEquals("Working hard.", does(car(effort = .6f)))
        assertEquals("the engine still glows just after a pull", "Working hard.", does(car(effort = 0f), heat = .9f))
        assertEquals("not known", null, does(LiveSnapshot(true, 0, 17, 0, null, null, null, null)))
    }

    /** Watching an old drive must not make anyone forget the one being recorded (the user, 2026-12-20). */
    @Test fun aPastDriveSaysWhatIsBeingRecorded() {
        assertEquals("Recording 00:42", recordingElsewhere(recording, 52_000))
        assertEquals("Recording paused", recordingElsewhere(paused, 52_000))
        assertEquals("a saved drive is no news here", null, recordingElsewhere(RecorderState(savedMs = 42_000), 52_000))
    }

    /** With the adapter the phone never dims, recording or not (the user, 2026-12-20). */
    @Test fun thePhoneStaysAwakeWithTheAdapter() {
        for (link in Link.entries) assertEquals(link.name, link == Link.LISTENING || link == Link.SILENT, RecorderState(link).keepsAwake)
        assertFalse("an example is not the car", RecorderState(Link.LISTENING, demo = true).keepsAwake)
        assertTrue("the cable came out of a drive", paused.keepsAwake)
    }

    @Test fun theBarSaysWhatAPressAndAHoldDo() {
        assertEquals(MarkWords("Mark moment", "Hold to speak"), markWords(paused = false, listening = false, told = null))
        assertEquals(MarkWords("Listening…", "Tap when you’re done"), markWords(paused = false, listening = true, told = null))
        assertEquals(MarkWords("Moment saved"), markWords(paused = false, listening = false, told = "Moment saved"))
        assertEquals("nothing to mark without the car", MarkWords("Paused", "Stop ends the drive", pressable = false), markWords(paused = true, listening = false, told = null))
        assertEquals("the driver can still say they are done", MarkWords("Listening…", "Tap when you’re done"), markWords(paused = true, listening = true, told = null))
        assertEquals("and hears what became of it, but marks nothing new", MarkWords("Words saved", pressable = false), markWords(paused = true, listening = false, told = "Words saved"))
    }

    @Test fun whatTheRowCanDo() {
        val connected = RecorderState(Link.LISTENING)
        assertEquals(Can(scan = true, practice = true, record = true), can(connected, Middle.ENGINE, anyScans = false))
        assertEquals("nothing to scan and nothing to look at", Can(scan = false, practice = true, record = false), can(RecorderState(), Middle.HOME, anyScans = false))
        assertEquals("past scans open without the adapter", Can(scan = true, practice = true, record = false), can(RecorderState(), Middle.HOME, anyScans = true))
        assertEquals(Can(scan = true, practice = false, record = true), can(connected, Middle.NEW_CAR, anyScans = false))
    }

    /** The time stands still with the cable out, and once the drive is saved while the bar closes. */
    @Test fun theTimeOfTheRecording() {
        assertEquals(42_000, recordedMs(recording, null, 52_000))
        assertEquals(20_000, recordedMs(paused, pausedAtMs = 30_000, nowMs = 52_000))
        assertEquals(41_000, recordedMs(RecorderState(Link.LISTENING, savedMs = 41_000), null, 99_000))
        assertEquals("00:42", clock(42_000))
        assertEquals("1:02:05", clock(3_725_000))
    }

    /** Said in minutes, or it would be read out every second. */
    @Test fun theTimeAsTalkBackSaysIt() {
        assertEquals("Recording, less than a minute", spokenTime(false, 59_000))
        assertEquals("Recording, 1 minute", spokenTime(false, 119_000))
        assertEquals("Paused, 62 minutes", spokenTime(true, 3_725_000))
    }

    @Test fun thePlaceInADriveAsTalkBackSaysIt() {
        assertEquals("In the first minute", spokenPlace(59_000))
        assertEquals("At 1 minute", spokenPlace(60_000))
        assertEquals("At 35 minutes", spokenPlace(35 * 60_000L + 5_000))
    }

    @Test fun theSmallWindowsFirstLine() {
        assertEquals("Not recording", pipTime(RecorderState(Link.LISTENING), null, 0))
        assertEquals("00:42", pipTime(recording, null, 52_000))
        assertEquals("Paused 00:20", pipTime(paused, 30_000, 52_000))
    }
}
