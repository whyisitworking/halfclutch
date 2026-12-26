package dev.cardiag.drive

import dev.cardiag.drive.DriveLifecycle.Effect.CONTINUE
import dev.cardiag.drive.DriveLifecycle.Effect.END
import dev.cardiag.drive.DriveLifecycle.Effect.PAUSE
import dev.cardiag.drive.DriveLifecycle.Effect.START
import dev.cardiag.drive.DriveLifecycle.State
import dev.cardiag.drive.Source.BOARD
import dev.cardiag.drive.Source.DEMO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriveLifecycleTest {
    private val life = DriveLifecycle()

    @Test fun trafficAloneNeverRecords() {
        for (t in 0L..100_000 step 100) { life.traffic(t); assertNull(life.tick(t)) }
        assertEquals(State.Idle, life.state)
    }

    @Test fun recordThenStop() {
        assertEquals(START, life.record(BOARD, 1_000))
        assertEquals(State.Recording(1_000), life.state)
        assertEquals(END, life.stop(5_000))
        assertEquals(State.Idle, life.state)
    }

    @Test fun recordTwiceDoesNothing() {
        life.record(BOARD, 0)
        assertNull(life.record(BOARD, 10))
    }

    @Test fun stopWhenIdleDoesNothing() = assertNull(life.stop(0))

    @Test fun silentForAMinuteEnds() {
        life.record(BOARD, 0); life.traffic(10_000)
        assertNull(life.tick(69_999))
        assertEquals(END, life.tick(70_000))
        assertEquals(START, life.record(BOARD, 71_000))
    }

    @Test fun recordWithNoTrafficCountsFromThePress() {
        life.traffic(0); life.record(BOARD, 50_000)
        assertNull(life.tick(109_999))
        assertEquals(END, life.tick(110_000))
    }

    @Test fun cableBackInTime() {
        life.record(BOARD, 0); life.traffic(5_000)
        assertEquals(PAUSE, life.unplugged(5_000))
        assertNull(life.tick(65_000))
        assertEquals(CONTINUE, life.plugged(BOARD, 65_000))
        assertNull("silence counts from the return", life.tick(124_999))
    }

    @Test fun cableBackTooLate() {
        life.record(BOARD, 0)
        life.unplugged(5_000)
        assertEquals(END, life.plugged(BOARD, 65_001))
        assertEquals(START, life.record(BOARD, 66_000))
    }

    @Test fun cableNeverBack() {
        life.record(BOARD, 0); life.unplugged(5_000)
        assertEquals(END, life.tick(65_001))
    }

    @Test fun stopWhileTheCableIsOut() {
        life.record(BOARD, 0); life.unplugged(5_000)
        assertEquals(END, life.stop(6_000))
    }

    /** Stopped by hand, the engine off and on again: the drive that begins by itself is another. */
    @Test fun oneThatBeginsByItselfIsAlwaysNew() {
        life.record(BOARD, 0); life.stop(10_000)
        assertEquals(START, life.record(BOARD, 30_000, anew = true))
    }

    @Test fun accidentalStopContinues() {
        life.record(BOARD, 0); life.stop(10_000)
        assertEquals(CONTINUE, life.record(BOARD, 70_000))
        life.stop(80_000)
        assertEquals(START, life.record(BOARD, 140_001))
    }

    @Test fun aDemoNeverContinuesARealDrive() {
        life.record(BOARD, 0); life.stop(10_000)
        assertEquals(START, life.record(DEMO, 11_000))
        life.unplugged(12_000)
        assertEquals(END, life.plugged(BOARD, 13_000))
    }

    @Test fun cableMattersOnlyWhileRecording() {
        assertNull(life.unplugged(0)); assertNull(life.plugged(BOARD, 5)); assertEquals(State.Idle, life.state)
    }
}
