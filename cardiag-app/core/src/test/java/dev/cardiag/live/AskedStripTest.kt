package dev.cardiag.live

import dev.cardiag.live.AskedStrip.Companion.ANSWERED
import dev.cardiag.live.AskedStrip.Companion.NO_REPLY
import dev.cardiag.live.AskedStrip.Companion.REFUSED
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AskedStripTest {
    private val strip = AskedStrip()
    private val ticks = AskedStrip.Ticks()
    private val module = 0x7D0

    private fun read(key: Int = module): List<Triple<Long, Int, Int>> {
        strip.read(key, 0, ticks)
        return (0 until ticks.count).map { Triple(ticks.tMs[it], ticks.kind[it], ticks.bytes[it]) }
    }

    /** At a question every 0.1 s, one tick per question, standing where its 60 ms of paper begins. */
    @Test fun aQuestionEveryTenthIsOneTickEach() {
        for (i in 0 until 10) strip.answered(module, REFUSED, 3, 1_000L + i * 100)
        val got = read()
        assertEquals(10, got.size)
        assertEquals(listOf(960L, 1_080L, 1_200L), got.take(3).map { it.first })
    }

    /** D49: the sweep of 22 (about 55 ms a question) merges into one tick per 60 ms, never closer. */
    @Test fun neverCloserThanSixtyMilliseconds() {
        for (i in 0 until 200) strip.answered(module, NO_REPLY, 0, i * 7L)
        val times = read().map { it.first }
        assertEquals(times.size, times.toSet().size)
        assertEquals(true, times.zipWithNext { a, b -> b - a }.all { it >= 60 })
        assertEquals(24, times.size) // 0..1393 ms in 60 ms pieces
    }

    /** Tall if anything in the 60 ms was answered, as tall as the longest reply; else refused; else no reply. */
    @Test fun theStrongestOutcomeInSixtyMillisecondsWins() {
        strip.answered(module, NO_REPLY, 0, 600)
        strip.answered(module, REFUSED, 3, 610)
        assertEquals(listOf(Triple(600L, REFUSED, 3)), read())
        strip.answered(module, ANSWERED, 12, 620)
        strip.answered(module, ANSWERED, 40, 630)
        strip.answered(module, ANSWERED, 8, 640)
        strip.answered(module, NO_REPLY, 0, 650)
        assertEquals(listOf(Triple(600L, ANSWERED, 40)), read())
    }

    @Test fun eachRowHasItsOwnTicks() {
        strip.answered(module, ANSWERED, 10, 100)
        strip.answered(0x7E0, REFUSED, 3, 100)
        assertEquals(listOf(Triple(60L, ANSWERED, 10)), read())
        assertEquals(listOf(Triple(60L, REFUSED, 3)), read(0x7E0))
        assertEquals(emptyList<Triple<Long, Int, Int>>(), read(0x7E8))
    }

    @Test fun onlyTheTicksAskedForAreRead() {
        for (i in 0 until 100) strip.answered(module, ANSWERED, 5, i * 100L)
        strip.read(module, fromMs = 5_000, into = ticks, untilMs = 6_000)
        assertEquals(true, (0 until ticks.count).all { ticks.tMs[it] in 5_000L..6_000L })
        assertEquals(10, ticks.count)
    }

    /** Rows taken off the paper forget their ticks; the rest keep theirs. */
    @Test fun rowsKeepTheirTicksWhileShown() {
        strip.show(listOf(AskedStrip.Row(AskedStrip.SWEEP, "7xx", "Sweep"), AskedStrip.Row(module, "7D0", "Found")))
        strip.answered(AskedStrip.SWEEP, NO_REPLY, 0, 100)
        strip.answered(module, ANSWERED, 9, 100)
        strip.show(listOf(AskedStrip.Row(module, "7D0", "Mode 21")))
        assertEquals(listOf("Mode 21"), strip.rows.map { it.line })
        assertEquals(1, read().size)
        assertEquals(0, read(AskedStrip.SWEEP).size)
    }

    @Test fun thePenFollowsTheRowBeingAsked() {
        assertNull(strip.asking)
        strip.asking(module)
        assertEquals(module, strip.asking)
        strip.asking(null)
        assertNull(strip.asking)
    }

    @Test fun clearForgetsEverything() {
        strip.show(listOf(AskedStrip.Row(module, "7D0", "Found")))
        strip.answered(module, ANSWERED, 9, 100)
        strip.asking(module)
        strip.clear()
        assertEquals(emptyList<AskedStrip.Row>(), strip.rows)
        assertNull(strip.asking)
        assertArrayEquals(intArrayOf(), IntArray(read().size))
    }
}
