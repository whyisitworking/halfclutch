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
        val dots = GasDots(1).apply { run(20f, 2000f, 0f) }
        assertEquals(0, dots.egrFront.count + dots.egrBehind.count)
        assertTrue(dots.air.count > 10 && dots.exhaust.count > 10)
    }

    @Test fun redDotsWhenEgrIsOpen() {
        val dots = GasDots(1).apply { run(20f, 1500f, .45f) }
        assertTrue(dots.egrFront.count + dots.egrBehind.count > 5)
    }

    @Test fun deadEngineMovesNothing() {
        val dots = GasDots(1).apply { run(5f, 1500f, .3f) }
        val before = dots.air.xy.copyOf()
        dots.step(1 / 60f, 0f, .3f, 12.3)
        assertArrayEquals(before, dots.air.xy, 0f)
    }

    @Test fun airKeepsPaceWithThePistons() {
        assertEquals(2 * GasDots.speed(1500f), GasDots.speed(3000f), .01f)
        assertEquals(630f, GasDots.speed(4500f), 1f)
    }

    @Test fun longPauseDoesNotThrowDotsAway() {
        val dots = GasDots(1)
        dots.step(30f, 2500f, .2f, 3.0)
        dots.run(1f, 2500f, .2f)
        for (set in listOf(dots.air, dots.exhaust)) for (i in 0 until set.count * 2) assertTrue(set.xy[i] in -20f..400f)
    }
}
