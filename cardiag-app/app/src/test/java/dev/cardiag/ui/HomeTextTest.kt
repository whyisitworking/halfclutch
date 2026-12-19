package dev.cardiag.ui

import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.live.LiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class HomeTextTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = 1_797_690_000_000 // 19 December 2026, evening in India
    private val day = 86_400_000L
    private val quiet = LiveSnapshot(5, 1073, 17, 0, 790f, null, null, null, null, true)
    private fun text(state: RecorderState, s: LiveSnapshot = quiet, drives: Int = 0, last: Long? = null) =
        homeText(state, s, "Verna", drives, last, now, zone)

    @Test fun unplugged() = text(RecorderState()).let {
        assertEquals("Plug in the board to wake the engine.", it.heading)
        assertEquals("Connect it to this phone, then switch on the ignition.", it.sentence)
        assertEquals("Watch a demo drive", it.button); assertEquals(HomeAction.DEMO, it.action)
        assertEquals("Not connected", it.status); assertFalse(it.connected)
        assertEquals("Connect the board first", it.scan)
    }

    @Test fun connected() = text(RecorderState(Link.LISTENING)).let {
        assertEquals("Your Verna is awake.", it.heading)
        assertEquals("Idling, with no errors.", it.sentence)
        assertEquals("Open live view", it.button); assertEquals(HomeAction.LIVE, it.action)
        assertEquals("Connected", it.status); assertTrue(it.connected)
        assertEquals("Do the parked check first", it.scan)
    }

    @Test fun engineOffAndErrors() {
        val off = LiveSnapshot(5, 1073, 17, 0, 0f, null, null, null, null, true)
        assertEquals("The ignition is on and the engine is off.", text(RecorderState(Link.LISTENING), off).sentence)
        val errors = LiveSnapshot(5, 1073, 17, 2, 1800f, null, null, null, null, true)
        assertEquals("Running, with 2 errors.", text(RecorderState(Link.LISTENING), errors).sentence)
    }

    @Test fun problems() {
        assertEquals("The car has gone quiet.", text(RecorderState(Link.SILENT)).heading)
        assertEquals("This isn’t a Cardiag board.", text(RecorderState(Link.NOT_OUR_BOARD)).heading)
        assertEquals("This board needs newer software.", text(RecorderState(Link.TOO_OLD)).heading)
        assertEquals("Less than 500 MB left.", text(RecorderState(Link.LISTENING, recording = true, storageLow = true)).heading)
        assertEquals("The drive could not be saved.", text(RecorderState(Link.LISTENING, storageFailed = true)).heading)
    }

    @Test fun demoIsNeverTakenForTheCar() = text(RecorderState(Link.LISTENING, demo = true, recording = true, demoDrive = true)).let {
        assertEquals("Recording demo", it.status)
        assertEquals("The demo is running.", it.heading)
        assertFalse("Verna" in it.toString())
    }

    @Test fun permissionIsExplainedAndCanBeAskedAgain() = text(RecorderState(Link.NEEDS_PERMISSION)).let {
        assertEquals("Allow Cardiag to use the board.", it.heading)
        assertEquals("Ask Android", it.button); assertEquals(HomeAction.ALLOW, it.action)
    }

    @Test fun connecting() = assertEquals("Connecting", text(RecorderState(Link.CONNECTING)).status)

    @Test fun cableOutWhileRecording() = text(RecorderState(Link.NONE, recording = true, paused = true)).let {
        assertEquals("The cable came out.", it.heading)
        assertEquals("Your drive is safe. Plug it back in within a minute and the same recording carries on.", it.sentence)
        assertEquals("End the drive now", it.button); assertEquals(HomeAction.END_DRIVE, it.action)
        assertEquals("Recording paused", it.status)
    }

    @Test fun pastDrives() {
        assertEquals("None yet", text(RecorderState()).drives)
        assertEquals("1 drive, today", text(RecorderState(), drives = 1, last = now - 3_600_000).drives)
        assertEquals("4 drives, the last one today", text(RecorderState(), drives = 4, last = now).drives)
        assertEquals("4 drives, the last one yesterday", text(RecorderState(), drives = 4, last = now - day).drives)
        assertEquals("4 drives, the last one on 12 December", text(RecorderState(), drives = 4, last = now - 7 * day).drives)
    }
}
