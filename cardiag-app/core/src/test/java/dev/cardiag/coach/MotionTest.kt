package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MotionTest {
    private fun feed(m: Motion, ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float, seconds: Int = 3) {
        for (t in 0..seconds * 100) m.hear(t * 10L, ax, ay, az, gx, gy, gz)
    }

    @Test fun flatStillPhoneIsNotTurning() {
        val m = Motion()
        feed(m, 0f, 0f, 9.81f, 0f, 0f, 0f)
        assertEquals(false, m.turning(3_000))
    }

    @Test fun yawAboutGravityIsTurning() {
        val m = Motion()
        feed(m, 9.81f, 0f, 0f, 0.3f, 0f, 0f)
        assertEquals(true, m.turning(3_000))
    }

    @Test fun spinAcrossGravityIsNotTurning() {
        val m = Motion()
        feed(m, 0f, 0f, 9.81f, 0.3f, 0f, 0f)
        assertEquals(false, m.turning(3_000))
    }

    @Test fun noReadingsMeansUnknown() {
        val m = Motion()
        assertNull(m.turning(0))
        assertNull(m.jolt(0))
    }

    @Test fun unknownWhileGravitySettlesAndAfterSilence() {
        val m = Motion()
        feed(m, 0f, 0f, 9.81f, 0f, 0f, 0f, seconds = 1)
        assertNull(m.turning(1_000))
        feed(m, 0f, 0f, 9.81f, 0f, 0f, 0f)
        assertEquals(false, m.turning(3_000))
        assertNull(m.turning(3_501))
        assertNull(m.jolt(3_501))
    }

    @Test fun turnRateIsEvenedOutAndKeepsItsSide() {
        val m = Motion()
        val r = Motion.Reading()
        feed(m, 0f, 0f, 9.81f, 0f, 0f, -0.3f)
        m.read(3_000, r)
        assertEquals(-0.3f, r.turnRate!!, 0.01f)
        // one shaken reading hardly moves it
        m.hear(3_010, 0f, 0f, 9.81f, 0f, 0f, 2f)
        m.read(3_010, r)
        assertEquals(-0.3f, r.turnRate!!, 0.07f)
        m.read(3_600, r)
        assertNull(r.turnRate)
    }

    @Test fun joltLeavesGravityOut() {
        val m = Motion()
        feed(m, 0f, 0f, 9.81f, 0f, 0f, 0f)
        assertEquals(0f, m.jolt(3_000)!!, 0.01f)
        m.hear(3_010, 0f, 0f, 14.81f, 0f, 0f, 0f)
        assertEquals(5f, m.jolt(3_010)!!, 0.2f)
    }
}
