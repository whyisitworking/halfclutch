package dev.cardiag.ui.engine

import dev.cardiag.ui.engine.EngineMotion.crownY
import dev.cardiag.ui.engine.EngineMotion.heat
import dev.cardiag.ui.engine.EngineMotion.lift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineMotionTest {
    private val four = Cylinders(listOf(1, 3, 4, 2))

    @Test fun firingOrderIs1342() =
        listOf(0, 2, 3, 1).forEachIndexed { k, cylinder -> assertEquals(0f, four.firing(k * 0.5, cylinder), 1e-4f) }

    /** Three cylinders fire every two thirds of a turn, in their own order. */
    @Test fun anyNumberOfCylindersFiresEvenly() {
        val three = Cylinders(listOf(1, 2, 3))
        listOf(0, 1, 2).forEachIndexed { k, cylinder -> assertEquals(0f, three.firing(k * 2.0 / 3, cylinder), 1e-4f) }
        assertEquals(listOf(1, 2, 0), (0..2).map(three::across))
        assertEquals(listOf(2, 3, 0, 1), (0..3).map(four::across))
    }

    @Test fun firingStaysInRange() {
        for (i in 0..400) for (c in 0..3) assertTrue(four.firing(i * 0.037, c) in 0f..<1f)
    }

    @Test fun pistonTopAndBottom() {
        assertEquals(133f, crownY(0f), .01f)
        assertEquals(191f, crownY(.25f), .01f)
        assertEquals(133f, crownY(.5f), .01f)
        assertEquals(191f, crownY(.75f), .01f)
    }

    @Test fun valvesStayShutWhileBurning() {
        for (i in 0..24) {
            assertEquals(0f, lift(i / 100f, EngineMotion.EXHAUST_OPENS), 0f)
            assertEquals(0f, lift(i / 100f, EngineMotion.INTAKE_OPENS), 0f)
        }
    }

    @Test fun valvesOpenFullyMidStroke() {
        assertEquals(1f, lift(.375f, EngineMotion.EXHAUST_OPENS), 1e-4f)
        assertEquals(1f, lift(.625f, EngineMotion.INTAKE_OPENS), 1e-4f)
    }

    @Test fun openValveNeverHitsThePiston() {
        for (i in 0..1000) {
            val f = i / 1000f
            val open = maxOf(lift(f, EngineMotion.EXHAUST_OPENS), lift(f, EngineMotion.INTAKE_OPENS)) * EngineMotion.VALVE_TRAVEL
            assertTrue("at $f", EngineMotion.HEAD + 2 + open <= crownY(f % 1f))
        }
    }

    /** Half the user's driving is below 13 % effort; that stays calm, and a firm push goes fully red. */
    @Test fun ordinaryDrivingStaysCalmAndAPushGoesRed() {
        assertTrue(heat(.12f) < .05f)
        assertTrue(heat(.29f) in .45f..1f)
        assertEquals(1f, heat(.5f), 0f)
    }

    @Test fun heatComesFastAndGoesSlowly() {
        val glow = Glow()
        repeat(12) { glow.step(1 / 120f, 1f) }
        assertTrue("${glow.heat}", glow.heat > .7f)
        repeat(60) { glow.step(1 / 120f, 0f) }
        assertTrue("half a second later it still glows", glow.heat > .3f)
        repeat(1_200) { glow.step(1 / 120f, 0f) }
        assertEquals(0f, glow.heat, .001f)
    }
}
