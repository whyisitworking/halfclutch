package dev.cardiag.ui

import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.live.DemoDrive
import dev.cardiag.live.LiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LiveTextTest {
    private val listening = LiveSnapshot(25_430, 1073, 17, 0, 790f, null, null, null, null, likelySpeed = true)
    private val idle = RecorderState(link = Link.LISTENING)
    private val recording = idle.copy(recording = true, sinceMs = 10_000)
    private fun text(state: RecorderState, s: LiveSnapshot = listening, nowMs: Long = 52_000) = liveText(state, s, nowMs, Locale.US)

    @Test fun beforeRecording() = text(idle).let {
        assertEquals("Not recording", it.status); assertEquals("", it.clock)
        assertEquals("Record", it.mainButton); assertFalse(it.stopVisible)
    }

    @Test fun whileRecording() = text(recording).let {
        assertEquals("Recording", it.status); assertEquals("00:42", it.clock)
        assertEquals("Something felt off", it.mainButton); assertTrue(it.stopVisible)
    }

    @Test fun longDrivesShowHours() = assertEquals("1:02:05", text(recording, nowMs = 10_000 + 3_725_000).clock)

    @Test fun afterStopping() = assertEquals("Saved, 00:42", text(idle.copy(savedMs = 42_000)).status)

    @Test fun recordingChangesNothingElse() {
        val a = text(idle); val b = text(recording)
        assertEquals(a.numbers, b.numbers); assertEquals(a.sentence, b.sentence); assertEquals(a.detail, b.detail)
    }

    @Test fun listeningOnly() = text(idle).let {
        assertEquals(listOf("1,073" to "messages a second", "17" to "types", "0" to "errors"), it.numbers)
        assertEquals("Listening only.", it.sentence)
        assertEquals("The parked check unlocks the rest.", it.detail)
    }

    @Test fun likelySpeedIsNeverANumber() = assertFalse("790" in text(idle).toString())

    @Test fun oneError() = assertEquals("1" to "error", text(idle, LiveSnapshot(5, 1, 1, 1, null, null, null, null, null, true)).numbers.last())

    @Test fun fullData() = text(idle.copy(demo = true), DemoDrive().at(40f)).let {
        assertEquals(listOf("2,430" to "rpm", "1,175" to "bar, fuel rail", "89" to "°C coolant"), it.numbers)
        assertEquals("Working hard.", it.sentence)
        assertEquals("42,598 messages, 17 types, no errors", it.detail)
        assertTrue(it.demo)
    }

    @Test fun idlingWithFullData() = assertEquals("Idling, steady.", text(idle, DemoDrive().at(11f)).sentence)

    @Test fun problemsAreSaid() {
        assertEquals("The car has gone quiet.", text(recording.copy(link = Link.SILENT)).sentence)
        assertEquals("The cable came out.", text(recording.copy(link = Link.NONE, paused = true)).sentence)
        assertEquals("Recording paused", text(recording.copy(link = Link.NONE, paused = true)).status)
        assertEquals("Less than 500 MB left.", text(recording.copy(storageLow = true)).sentence)
        assertEquals("The drive could not be saved.", text(idle.copy(storageFailed = true)).sentence)
    }
}
