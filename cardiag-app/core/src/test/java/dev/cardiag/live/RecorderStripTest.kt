package dev.cardiag.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderStripTest {
    private val strip = RecorderStrip()
    private val ticks = RecorderStrip.Ticks(256)

    @Test fun oneTickForEverySixMessages() {
        for (i in 0 until 600) strip.onFrame(0x2C0, 0, i * 10L)
        strip.read(0x2C0, fromMs = 0, into = ticks)
        assertEquals(100, ticks.count)
        strip.read(0x5A0, 0, ticks)
        assertEquals(0, ticks.count)
    }

    @Test fun tallerWhenMoreChanged() {
        for (i in 0 until 6) strip.onFrame(0x2C0, 0, i * 10L)
        for (i in 6 until 12) strip.onFrame(0x2C0, if (i == 8) 30 else 0, i * 10L)
        strip.read(0x2C0, 0, ticks)
        assertTrue(ticks.height[1] > ticks.height[0])
        assertTrue(ticks.height.take(2).all { it in .28f..1f })
    }

    @Test fun firstMessageShowsAtOnce() {
        strip.onFrame(0x5A0, 0, 5)
        strip.read(0x5A0, 0, ticks)
        assertEquals(1, ticks.count)
    }

    private fun spacing(periodMs: Double, jitter: (Int) -> Long = { 0 }): List<Long> {
        for (i in 0 until 1_500) strip.onFrame(0x2C0, 0, (i * periodMs).toLong() + jitter(i))
        strip.read(0x2C0, 0, ticks)
        return ticks.tMs.take(ticks.count).zipWithNext { a, b -> b - a }
    }

    /** The approved picture has one line every 60 ms on the fastest rows; more than that flickers. */
    @Test fun aBusyCarDrawsNoMoreLinesThanTheApprovedPicture() {
        val gaps = spacing(periodMs = 5.0)
        assertTrue("$gaps", gaps.all { it >= 60 })
    }

    @Test fun theUsualRateIsTheApprovedPicture() = assertTrue(spacing(10.0).all { it == 60L })

    /** Messages arrive in bunches over USB; the lines must still be evenly spaced. */
    @Test fun bunchedMessagesStillMakeEvenLines() {
        val gaps = spacing(10.0) { i -> -(i % 4) * 3L + 9 }.drop(3)
        assertTrue("$gaps", gaps.all { it in 58..62 })
    }

    @Test fun oneTypeDoesNotShowAsAnother() {
        strip.onFrame(0x123, 5, 1)
        strip.read(0x2C0, 0, ticks)
        assertEquals(0, ticks.count)
    }

    /** Once a second gives one tick every six seconds, more than the paper is wide. Its name must stay lit. */
    @Test fun aRowHeardOnceStaysHeard() {
        assertEquals(false, strip.heard(0x5A0))
        strip.onFrame(0x5A0, 0, 5)
        strip.read(0x5A0, fromMs = 60_000, into = ticks)
        assertEquals(0, ticks.count)
        assertEquals(true, strip.heard(0x5A0))
        strip.clear()
        assertEquals(false, strip.heard(0x5A0))
    }

    @Test fun rareMessagesGetHeavierTicks() {
        for (i in 0 until 100) { strip.onFrame(0x2C0, 0, i * 10L); strip.onFrame(0x5A0, 0, i * 100L) }
        assertEquals(false, strip.rare(0x2C0)); assertEquals(true, strip.rare(0x5A0))
    }
}
