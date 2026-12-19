package dev.cardiag.ui.engine

import dev.cardiag.ui.engine.EngineMotion.crownY
import dev.cardiag.ui.engine.EngineMotion.firing
import dev.cardiag.ui.engine.EngineMotion.heat
import dev.cardiag.ui.engine.EngineMotion.lift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineMotionTest {
    @Test fun firingOrderIs1342() =
        listOf(0, 2, 3, 1).forEachIndexed { k, cylinder -> assertEquals(0f, firing(k * 0.5, cylinder), 1e-4f) }

    @Test fun firingStaysInRange() {
        for (i in 0..400) for (c in 0..3) assertTrue(firing(i * 0.037, c) in 0f..<1f)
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

    @Test fun cruiseStaysCalm() {
        assertEquals(0f, heat(.35f), 0f)
        assertEquals(.5f, heat(.63f), .001f)
        assertEquals(1f, heat(.9f), 0f)
    }
}
