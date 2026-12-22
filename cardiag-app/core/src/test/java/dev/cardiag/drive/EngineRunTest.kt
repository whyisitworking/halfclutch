package dev.cardiag.drive

import dev.cardiag.drive.EngineRun.Effect.END
import dev.cardiag.drive.EngineRun.Effect.START
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineRunTest {
    private val run = EngineRun(runningRpm = 400f)

    @Test fun startsWhenTheEngineTurns() {
        run.heard(0)
        assertNull(run.moment(null))
        assertNull(run.moment(0f))
        assertNull(run.moment(399f))
        assertFalse(run.running)
        assertEquals(START, run.moment(400f))
        assertTrue(run.running)
        assertNull(run.moment(800f))
    }

    @Test fun aStallDoesNotEnd() {
        run.moment(800f)
        assertNull(run.moment(0f))
        assertNull(run.moment(null))
        assertTrue(run.running)
    }

    @Test fun overTwoSecondsOfSilenceEnds() {
        run.heard(1_000)
        run.moment(800f)
        assertNull(run.silence(3_000))
        assertEquals(END, run.silence(3_001))
        assertFalse(run.running)
        assertNull(run.silence(10_000))
        // it ended with the last message
        assertEquals(1_000, run.lastHeardMs)
    }

    @Test fun aMessageKeepsItGoing() {
        run.heard(0)
        run.moment(800f)
        run.heard(1_900)
        assertNull(run.silence(3_500))
        assertTrue(run.running)
    }

    @Test fun silenceWithNoDriveDoesNothing() {
        run.heard(0)
        assertNull(run.silence(60_000))
    }

    @Test fun leavingTheFrontEnds() {
        assertNull(run.leftFront())
        run.moment(800f)
        assertEquals(END, run.leftFront())
        assertFalse(run.running)
        assertNull(run.leftFront())
        // back in front, the engine's next turn is a new drive
        assertEquals(START, run.moment(800f))
    }

    @Test fun nobodyWatchingEnds() {
        assertNull(run.stop())
        run.moment(800f)
        assertEquals(END, run.stop())
        assertFalse(run.running)
    }
}
