package dev.cardiag.drive

import dev.cardiag.drive.DriveLifecycle.Effect.CONTINUE
import dev.cardiag.drive.DriveLifecycle.Effect.END
import dev.cardiag.drive.DriveLifecycle.Effect.PAUSE
import dev.cardiag.drive.DriveLifecycle.Effect.START
import dev.cardiag.drive.DriveLifecycle.State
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
        assertEquals(START, life.record(1_000))
        assertEquals(State.Recording(1_000), life.state)
        assertEquals(END, life.stop(5_000))
        assertEquals(State.Idle, life.state)
    }

    @Test fun recordTwiceDoesNothing() {
        life.record(0)
        assertNull(life.record(10))
    }

    @Test fun stopWhenIdleDoesNothing() = assertNull(life.stop(0))

    @Test fun silentForAMinuteEnds() {
        life.record(0); life.traffic(10_000)
        assertNull(life.tick(69_999))
        assertEquals(END, life.tick(70_000))
        assertEquals(START, life.record(71_000))
    }

    @Test fun recordWithNoTrafficCountsFromThePress() {
        life.traffic(0); life.record(50_000)
        assertNull(life.tick(109_999))
        assertEquals(END, life.tick(110_000))
    }

    @Test fun cableBackInTime() {
        life.record(0); life.traffic(5_000)
        assertEquals(PAUSE, life.unplugged(5_000))
        assertNull(life.tick(65_000))
        assertEquals(CONTINUE, life.plugged(65_000))
        assertNull("silence counts from the return", life.tick(124_999))
    }

    @Test fun cableBackTooLate() {
        life.record(0)
        life.unplugged(5_000)
        assertEquals(END, life.plugged(65_001))
        assertEquals(START, life.record(66_000))
    }

    @Test fun cableNeverBack() {
        life.record(0); life.unplugged(5_000)
        assertEquals(END, life.tick(65_001))
    }

    @Test fun stopWhileTheCableIsOut() {
        life.record(0); life.unplugged(5_000)
        assertEquals(END, life.stop(6_000))
    }

    @Test fun accidentalStopContinues() {
        life.record(0); life.stop(10_000)
        assertEquals(CONTINUE, life.record(70_000))
        life.stop(80_000)
        assertEquals(START, life.record(140_001))
    }

    @Test fun cableMattersOnlyWhileRecording() {
        assertNull(life.unplugged(0)); assertNull(life.plugged(5)); assertEquals(State.Idle, life.state)
    }
}
