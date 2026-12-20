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
    @Test fun theButtonSaysWhatWasDoneOnceItIs() {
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

    private fun car(rpm: Float = 1_452f, speed: Float = 38f, effort: Float = .12f, errors: Int = 0) = LiveSnapshot(
        true, 1073, 17, errors, rpm, speed, effort, 88.5f,
    )
    private val connected = RecorderState(link = Link.LISTENING)
    private val recording = connected.copy(recording = true, sinceMs = 10_000)
    private fun text(state: RecorderState, s: LiveSnapshot = car(), nowMs: Long = 52_000) = liveText("Hyundai Verna, 1.6 L diesel", state, s, EngineMotion.heat(s.effort ?: 0f), nowMs, Locale.US)

    /** A moving engine already says "connected", so the top names the car instead (the user, 2026-12-20). */
    @Test fun theTopNamesTheCarAndSaysIfItIsRecording() {
        assertEquals("Not connected" to "", text(RecorderState()).let { it.title to it.recording })
        assertEquals("Hyundai Verna, 1.6 L diesel" to "", text(connected).let { it.title to it.recording })
        assertEquals("Hyundai Verna, 1.6 L diesel" to "Recording 00:42", text(recording).let { it.title to it.recording })
        assertEquals("Hyundai Verna, 1.6 L diesel" to "", text(RecorderState(Link.SILENT)).let { it.title to it.recording })
    }

    @Test fun asleepOnlyWithoutABoard() {
        for (link in Link.entries) assertEquals(link.name, link == Link.LISTENING || link == Link.SILENT, text(RecorderState(link)).readout.awake)
    }

    @Test fun asleepShowsNoNumbers() = text(RecorderState()).let {
        assertEquals(listOf("–" to "rpm", "–" to "km/h", "–" to "°C coolant"), it.readout.numbers)
        assertEquals("Plug in the adapter to wake the engine.", it.readout.sentence)
        assertEquals("Then switch on the ignition.", it.readout.detail)
        assertEquals("Watch a sample drive", it.button); assertEquals(MainAction.SAMPLE, it.action)
    }

    @Test fun theNumbersOfTheReferencePage() = assertEquals(
        listOf("1,450" to "rpm", "38" to "km/h", "89" to "°C coolant"), text(connected).readout.numbers,
    )

    @Test fun aCarWhoseBytesAreUnknownShowsItsMessages() = assertEquals(
        listOf("1,073" to "messages/s", "17" to "types", "0" to "errors"),
        text(connected, LiveSnapshot(false, 1073, 17, 0, null, null, null, null)).readout.numbers,
    )

    @Test fun whileRecording() = text(recording).let {
        assertEquals("Something felt off", it.button)
        assertEquals(MainAction.MARK, it.action)
    }

    @Test fun longDrivesShowHours() = assertEquals("Recording 1:02:05", text(recording, nowMs = 10_000 + 3_725_000).recording)

    @Test fun afterStopping() = assertEquals("Saved, 00:42", text(connected.copy(savedMs = 42_000)).recording)

    @Test fun recordingChangesNothingElse() {
        val a = text(connected); val b = text(recording)
        assertEquals(a.readout.numbers, b.readout.numbers); assertEquals(a.readout.sentence, b.readout.sentence); assertEquals(a.readout.detail, b.readout.detail)
    }

    @Test fun whatTheCarIsDoing() {
        assertEquals("The ignition is on and the engine is off.", text(connected, car(rpm = 0f, speed = 0f)).readout.sentence)
        assertEquals("Idling, steady.", text(connected, car(rpm = 780f, speed = 0f)).readout.sentence)
        assertEquals("Cruising.", text(connected).readout.sentence)
        assertEquals("Pulling.", text(connected, car(effort = .3f)).readout.sentence)
        assertEquals("Working hard.", text(connected, car(effort = .6f)).readout.sentence)
        assertEquals("", text(connected, car(errors = 2)).readout.detail)
    }

    @Test fun theSampleIsNeverTakenForTheCar() = text(connected.copy(demo = true)).let {
        assertEquals("Sample drive", it.title); assertTrue(it.sample)
        assertEquals("Sample drive", text(recording.copy(demo = true, demoDrive = true)).title)
    }

    @Test fun permission() = text(RecorderState(Link.NEEDS_PERMISSION)).let {
        assertEquals("Allow Cardiag to use the adapter.", it.readout.sentence)
        assertEquals("Ask Android", it.button); assertEquals(MainAction.ALLOW, it.action)
    }

    @Test fun cableOut() = text(recording.copy(link = Link.NONE, paused = true)).let {
        assertEquals("Recording paused", it.title); assertFalse(it.readout.awake)
        assertEquals("The cable came out.", it.readout.sentence)
        assertEquals("End the drive now", it.button); assertEquals(MainAction.END_DRIVE, it.action)
    }

    @Test fun otherProblems() {
        assertEquals("The car has gone quiet.", text(RecorderState(Link.SILENT)).readout.sentence)
        assertEquals("This isn’t a Cardiag adapter.", text(RecorderState(Link.NOT_OUR_BOARD)).readout.sentence)
        assertEquals("This adapter needs newer software.", text(RecorderState(Link.TOO_OLD)).readout.sentence)
        assertEquals("Connecting", text(RecorderState(Link.CONNECTING)).title)
        assertEquals("Less than 500 MB left.", text(recording.copy(storageLow = true)).readout.sentence)
        assertEquals("The drive could not be saved.", text(connected.copy(storageFailed = true)).readout.sentence)
    }

    /** The cable is back but Android's question was dismissed: say so, instead of "The cable came out". */
    @Test fun missingPermissionComesBeforeThePausedDrive() = text(recording.copy(link = Link.NEEDS_PERMISSION, paused = true)).let {
        assertEquals("Allow Cardiag to use the adapter.", it.readout.sentence)
        assertEquals(MainAction.ALLOW, it.action)
    }

    /** A tap while connecting must not start the sample in the adapter's place. */
    @Test fun nothingToPressWhileConnecting() = assertEquals(MainAction.WAIT, text(RecorderState(Link.CONNECTING)).action)

    @Test fun theMark() = assertEquals(
        listOf(StatusMark.EMPTY, StatusMark.FULL, StatusMark.RED, StatusMark.EMPTY),
        listOf(RecorderState(), connected, recording, recording.copy(link = Link.NONE, paused = true)).map { text(it).mark },
    )

    /** The words say what the eye sees: the engine still glows just after a pull. */
    @Test fun theWordsFollowTheGlow() =
        assertEquals("Working hard.", liveText("", connected, car(effort = 0f), heat = .9f, nowMs = 0, locale = Locale.US).readout.sentence)

    @Test fun aPastDriveReadsLikeTheLiveOne() {
        val heat = EngineMotion.heat(.12f)
        val past = replayReadout(car(), heat, waiting = false, Locale.US)
        assertEquals(text(connected).readout, past)
        val nothing = LiveSnapshot(true, 0, 17, 0, null, null, null, null)
        assertEquals("One moment.", replayReadout(nothing, 0f, waiting = true).sentence)
        assertEquals("Nothing was recorded here.", replayReadout(nothing, 0f, waiting = false).sentence)
    }

    /** Another car is named "Connected" and not read, live or later (the user, 2026-12-20). */
    @Test fun anotherCarIsNeverCalledByTheKnownOnesName() {
        val stranger = LiveSnapshot(false, 1073, 40, 0, null, null, null, null)
        assertEquals("Connected", text(connected, stranger).title)
        assertEquals("This car is new to Cardiag.", text(connected, stranger).readout.sentence)
        assertEquals(text(connected, stranger).readout, replayReadout(stranger, 0f, waiting = false, Locale.US))
        val unclear = stranger.copy(known = null)
        assertEquals("Connected", text(connected, unclear).title)
        assertEquals("no numbers that vanish a second later", "–", text(connected, unclear).readout.numbers[0].first)
        assertEquals("Hearing your car.", text(connected, unclear).readout.sentence)
    }

    /** Watching an old drive must not make anyone forget the one being recorded (the user, 2026-12-20). */
    @Test fun aPastDriveSaysWhatIsBeingRecorded() {
        assertEquals("Recording 00:42", recordingElsewhere(recording, 52_000))
        assertEquals("Recording paused", recordingElsewhere(recording.copy(link = Link.NONE, paused = true), 52_000))
        assertEquals("", recordingElsewhere(connected, 52_000))
        assertEquals("a saved drive is no news here", "", recordingElsewhere(connected.copy(savedMs = 42_000), 52_000))
    }

    /** With the adapter the phone never dims, recording or not (the user, 2026-12-20). */
    @Test fun thePhoneStaysAwakeWithTheAdapter() {
        for (link in Link.entries) assertEquals(link.name, link == Link.LISTENING || link == Link.SILENT, RecorderState(link).keepsAwake)
        assertFalse("a sample is not the car", connected.copy(demo = true).keepsAwake)
        assertTrue("the cable came out of a drive", RecorderState(recording = true, paused = true).keepsAwake)
    }
}
