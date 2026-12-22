package dev.cardiag.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineRunTest {
    private val run = EngineRun(runningRpm = 400f)

    @Test fun startsWhenTheEngineTurns() {
        run.heard(0)
        assertFalse(run.starts(null))
        assertFalse(run.starts(0f))
        assertFalse(run.starts(399f))
        assertFalse(run.running)
        assertTrue(run.starts(400f))
        assertTrue(run.running)
        assertFalse(run.starts(800f))
    }

    @Test fun aStallDoesNotEnd() {
        run.starts(800f)
        assertFalse(run.starts(0f))
        assertFalse(run.starts(null))
        assertTrue(run.running)
    }

    @Test fun overTwoSecondsOfSilenceEnds() {
        run.heard(1_000)
        run.starts(800f)
        assertFalse(run.endsInSilence(3_000))
        assertTrue(run.endsInSilence(3_001))
        assertFalse(run.running)
        assertFalse(run.endsInSilence(10_000))
        // it ended with the last message
        assertEquals(1_000, run.lastHeardMs)
    }

    @Test fun aMessageKeepsItGoing() {
        run.heard(0)
        run.starts(800f)
        run.heard(1_900)
        assertFalse(run.endsInSilence(3_500))
        assertTrue(run.running)
    }

    @Test fun silenceWithNoDriveDoesNothing() {
        run.heard(0)
        assertFalse(run.endsInSilence(60_000))
    }

    @Test fun leavingTheFrontEnds() {
        assertFalse(run.endsLeavingFront())
        run.starts(800f)
        assertTrue(run.endsLeavingFront())
        assertFalse(run.running)
        assertFalse(run.endsLeavingFront())
        // back in front, the engine's next turn is a new drive
        assertTrue(run.starts(800f))
    }

    @Test fun nobodyWatchingEnds() {
        assertFalse(run.endsUnwatched())
        run.starts(800f)
        assertTrue(run.endsUnwatched())
        assertFalse(run.running)
    }
}
