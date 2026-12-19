package dev.cardiag.ui

import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.Reading
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LiveTextTest {
    private fun car(rpm: Float = 1_452f, speed: Float = 38f, effort: Float = .12f, errors: Int = 0) = LiveSnapshot(
        25_430, 1073, 17, errors, Reading(rpm, false), Reading(speed, true), Reading(effort, true), Reading(88.5f, true), null,
    )
    private val connected = RecorderState(link = Link.LISTENING)
    private val recording = connected.copy(recording = true, sinceMs = 10_000)
    private fun text(state: RecorderState, s: LiveSnapshot = car(), nowMs: Long = 52_000) = liveText("Hyundai Verna, 1.6 L diesel", state, s, nowMs, Locale.US)

    /** A moving engine already says "connected", so the top names the car instead (the user, 2026-12-20). */
    @Test fun theTopNamesTheCarAndSaysIfItIsRecording() {
        assertEquals("Not connected" to "", text(RecorderState()).let { it.title to it.recording })
        assertEquals("Hyundai Verna, 1.6 L diesel" to "", text(connected).let { it.title to it.recording })
        assertEquals("Hyundai Verna, 1.6 L diesel" to "Recording 00:42", text(recording).let { it.title to it.recording })
        assertEquals("Hyundai Verna, 1.6 L diesel" to "", text(RecorderState(Link.SILENT)).let { it.title to it.recording })
    }

    @Test fun asleepOnlyWithoutABoard() {
        for (link in Link.entries) assertEquals(link.name, link == Link.LISTENING || link == Link.SILENT, text(RecorderState(link)).awake)
    }

    @Test fun asleepShowsNoNumbers() = text(RecorderState()).let {
        assertEquals(listOf("–" to "rpm", "–" to "km/h", "–" to "°C coolant"), it.numbers)
        assertEquals("Plug in the adapter to wake the engine.", it.sentence)
        assertEquals("Then switch on the ignition.", it.detail)
        assertEquals("Watch a sample drive", it.button); assertEquals(MainAction.SAMPLE, it.action)
        assertFalse(it.stopVisible)
    }

    @Test fun theNumbersOfTheReferencePage() = assertEquals(
        listOf("1,450" to "rpm", "38" to "km/h", "89" to "°C coolant"), text(connected).numbers,
    )

    @Test fun aCarWhoseBytesAreUnknownShowsItsMessages() = assertEquals(
        listOf("1,073" to "messages a second", "17" to "types", "0" to "errors"),
        text(connected, LiveSnapshot(9, 1073, 17, 0, null, null, null, null, null)).numbers,
    )

    @Test fun whileRecording() = text(recording).let {
        assertEquals("Something felt off", it.button)
        assertEquals(MainAction.MARK, it.action); assertTrue(it.stopVisible)
    }

    @Test fun longDrivesShowHours() = assertEquals("Recording 1:02:05", text(recording, nowMs = 10_000 + 3_725_000).recording)

    @Test fun afterStopping() = assertEquals("Saved, 00:42", text(connected.copy(savedMs = 42_000)).recording)

    @Test fun recordingChangesNothingElse() {
        val a = text(connected); val b = text(recording)
        assertEquals(a.numbers, b.numbers); assertEquals(a.sentence, b.sentence); assertEquals(a.detail, b.detail)
    }

    @Test fun whatTheCarIsDoing() {
        assertEquals("The ignition is on and the engine is off.", text(connected, car(rpm = 0f, speed = 0f)).sentence)
        assertEquals("Idling, steady.", text(connected, car(rpm = 780f, speed = 0f)).sentence)
        assertEquals("Cruising.", text(connected).sentence)
        assertEquals("Pulling.", text(connected, car(effort = .3f)).sentence)
        assertEquals("Working hard.", text(connected, car(effort = .6f)).sentence)
        assertEquals("25,430 messages, 17 types, 2 errors", text(connected, car(errors = 2)).detail)
    }

    @Test fun theSampleIsNeverTakenForTheCar() = text(connected.copy(demo = true)).let {
        assertEquals("Sample drive", it.title); assertTrue(it.sample)
        assertEquals("Sample drive", text(recording.copy(demo = true, demoDrive = true)).title)
    }

    @Test fun permission() = text(RecorderState(Link.NEEDS_PERMISSION)).let {
        assertEquals("Allow Cardiag to use the adapter.", it.sentence)
        assertEquals("Ask Android", it.button); assertEquals(MainAction.ALLOW, it.action)
    }

    @Test fun cableOut() = text(recording.copy(link = Link.NONE, paused = true)).let {
        assertEquals("Recording paused", it.title); assertFalse(it.awake)
        assertEquals("The cable came out.", it.sentence)
        assertEquals("End the drive now", it.button); assertEquals(MainAction.END_DRIVE, it.action)
        assertFalse("one way to end it is enough", it.stopVisible)
    }

    @Test fun otherProblems() {
        assertEquals("The car has gone quiet.", text(RecorderState(Link.SILENT)).sentence)
        assertEquals("This isn’t a Cardiag adapter.", text(RecorderState(Link.NOT_OUR_BOARD)).sentence)
        assertEquals("This adapter needs newer software.", text(RecorderState(Link.TOO_OLD)).sentence)
        assertEquals("Connecting", text(RecorderState(Link.CONNECTING)).title)
        assertEquals("Less than 500 MB left.", text(recording.copy(storageLow = true)).sentence)
        assertEquals("The drive could not be saved.", text(connected.copy(storageFailed = true)).sentence)
    }
}
