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
import java.util.Locale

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
    private fun text(s: LiveSnapshot, heat: Float = EngineMotion.heat(s.effort ?: 0f), waiting: Boolean = false) = replayReadout(s, heat, waiting, Locale.US)
    private val recording = RecorderState(link = Link.LISTENING, recording = true, sinceMs = 10_000)
    private val paused = recording.copy(link = Link.NONE, paused = true)

    @Test fun theNumbersOfTheReferencePage() = assertEquals(listOf("1,450" to "rpm", "38" to "km/h", "89" to "°C coolant"), text(car()).numbers)

    @Test fun whatAPastDrivesEngineWasDoing() {
        assertEquals("The ignition is on and the engine is off.", text(car(rpm = 0f, speed = 0f)).sentence)
        assertEquals("Idling, steady.", text(car(rpm = 780f, speed = 0f)).sentence)
        assertEquals("Cruising.", text(car()).sentence)
        assertEquals("Pulling.", text(car(effort = .3f)).sentence)
        assertEquals("Working hard.", text(car(effort = .6f)).sentence)
        assertEquals("the engine still glows just after a pull", "Working hard.", text(car(effort = 0f), heat = .9f).sentence)
        val nothing = LiveSnapshot(true, 0, 17, 0, null, null, null, null)
        assertEquals("One moment.", text(nothing, waiting = true).sentence)
        assertEquals("Nothing was recorded here.", text(nothing).sentence)
        assertEquals("–", text(nothing).numbers[0].first)
    }

    @Test fun aPastDriveOfAnotherCarShowsItsMessages() = text(LiveSnapshot(false, 1073, 40, 0, null, null, null, null)).let {
        assertEquals(listOf("1,073" to "messages/s", "40" to "types", "0" to "errors"), it.numbers)
        assertEquals("This car is new to Cardiag.", it.sentence)
        assertEquals("Its messages can be recorded, but not read yet.", it.detail)
    }

    /** Watching an old drive must not make anyone forget the one being recorded (the user, 2026-12-20). */
    @Test fun aPastDriveSaysWhatIsBeingRecorded() {
        assertEquals("Recording 00:42", recordingElsewhere(recording, 52_000))
        assertEquals("Recording paused", recordingElsewhere(paused, 52_000))
        assertEquals("a saved drive is no news here", "", recordingElsewhere(RecorderState(savedMs = 42_000), 52_000))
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
        assertEquals(Can(scan = true, coach = true, record = true), can(connected, Middle.ENGINE, anyScans = false))
        assertEquals("nothing to scan and nothing to look at", Can(scan = false, coach = true, record = false), can(RecorderState(), Middle.HOME, anyScans = false))
        assertEquals("past scans open without the adapter", Can(scan = true, coach = true, record = false), can(RecorderState(), Middle.HOME, anyScans = true))
        assertEquals(Can(scan = true, coach = false, record = true), can(connected, Middle.NEW_CAR, anyScans = false))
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

    @Test fun theSmallWindowsFirstLine() {
        assertEquals("Not recording", pipTime(RecorderState(Link.LISTENING), null, 0))
        assertEquals("00:42", pipTime(recording, null, 52_000))
        assertEquals("Paused 00:20", pipTime(paused, 30_000, 52_000))
    }
}
