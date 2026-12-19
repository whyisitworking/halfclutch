package dev.cardiag.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderStripTest {
    private val strip = RecorderStrip(listOf(0x2C0, 0x5A0))
    private val ticks = RecorderStrip.Ticks(256)

    @Test fun oneTickForEverySixMessages() {
        for (i in 0 until 600) strip.onFrame(0x2C0, 0, i * 10L)
        strip.read(row = 0, fromMs = 0, into = ticks)
        assertEquals(100, ticks.count)
        strip.read(1, 0, ticks)
        assertEquals(0, ticks.count)
    }

    @Test fun tallerWhenMoreChanged() {
        for (i in 0 until 6) strip.onFrame(0x2C0, 0, i * 10L)
        for (i in 6 until 12) strip.onFrame(0x2C0, if (i == 8) 30 else 0, i * 10L)
        strip.read(0, 0, ticks)
        assertTrue(ticks.height[1] > ticks.height[0])
        assertTrue(ticks.height.take(2).all { it in .28f..1f })
    }

    @Test fun firstMessageShowsAtOnce() {
        strip.onFrame(0x5A0, 0, 5)
        strip.read(1, 0, ticks)
        assertEquals(1, ticks.count)
    }

    @Test fun strangersAreIgnored() {
        strip.onFrame(0x123, 5, 1)
        strip.read(0, 0, ticks)
        assertEquals(0, ticks.count)
    }
}
