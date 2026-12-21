package dev.cardiag.ui.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GasDotsTest {
    private fun GasDots.run(seconds: Float, rpm: Float, egr: Float) {
        var crank = 0.0
        repeat((seconds * 60).toInt()) {
            crank += rpm / 60.0 / EngineMotion.SLOWED / 60
            step(1 / 60f, rpm, egr, crank)
        }
    }

    @Test fun noRedDotsWhenEgrIsClosed() {
        val dots = GasDots(1, Cylinders(listOf(1, 3, 4, 2))).apply { run(20f, 2000f, 0f) }
        assertEquals(0, dots.egrFront.count + dots.egrBehind.count)
        assertTrue(dots.air.count > 10 && dots.exhaust.count > 10)
    }

    @Test fun redDotsWhenEgrIsOpen() {
        val dots = GasDots(1, Cylinders(listOf(1, 3, 4, 2))).apply { run(20f, 1500f, .45f) }
        assertTrue(dots.egrFront.count + dots.egrBehind.count > 5)
    }

    @Test fun deadEngineMovesNothing() {
        val dots = GasDots(1, Cylinders(listOf(1, 3, 4, 2))).apply { run(5f, 1500f, .3f) }
        val before = dots.air.xy.copyOf()
        dots.step(1 / 60f, 0f, .3f, 12.3)
        assertArrayEquals(before, dots.air.xy, 0f)
    }

    @Test fun airKeepsPaceWithThePistons() {
        assertEquals(2 * GasDots.speed(1500f, 4), GasDots.speed(3000f, 4), .01f)
        // a piston of the slowed engine at 4,500 rpm goes 1,500 / 60 turns a second, 4 × 29 units each; the air is shown at half that
        assertEquals(1450f, GasDots.speed(4500f, 4), 1f)
        // three cylinders draw in three quarters of the time, so the air in the shared pipe is that much slower
        assertEquals(.75f * GasDots.speed(4500f, 4), GasDots.speed(4500f, 3), .01f)
    }

    @Test fun fastAirStreaksAndStillAirIsADot() {
        val dots = GasDots(1, Cylinders(listOf(1, 3, 4, 2))).apply { run(5f, 4500f, 0f) }
        val longest = (0 until dots.air.count).maxOf { i -> dots.air.xy.let { kotlin.math.hypot(it[i * 4 + 2] - it[i * 4], it[i * 4 + 3] - it[i * 4 + 1]) } }
        // one step of 1/60 s at 1,450 units a second, pace up to 1.2, through the shutter
        assertTrue("$longest", longest in 15f..1450f * 1.2f / 60 * EngineMotion.SHUTTER + .1f)
        val waiting = GasDots(1, Cylinders(listOf(1, 3, 4, 2))).apply { run(20f, 800f, 0f) }
        assertTrue((0 until waiting.air.count).any { i -> waiting.air.xy.let { it[i * 4 + 2] - it[i * 4] < .02f && it[i * 4 + 3] == it[i * 4 + 1] } })
    }

    @Test fun longPauseDoesNotThrowDotsAway() {
        val dots = GasDots(1, Cylinders(listOf(1, 3, 4, 2)))
        dots.step(30f, 2500f, .2f, 3.0)
        dots.run(1f, 2500f, .2f)
        for (set in listOf(dots.air, dots.exhaust)) for (i in 0 until set.count * 4) assertTrue(set.xy[i] in -20f..400f)
    }
}
