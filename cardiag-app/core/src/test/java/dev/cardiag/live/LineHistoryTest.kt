package dev.cardiag.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineHistoryTest {
    private val out = LineHistory.Window(64)

    @Test fun returnsTheWindowOldestFirst() {
        val h = LineHistory(64)
        for (i in 0..9) h.add(i * 100L, i * 10f, i / 10f)
        h.read(fromMs = 500, into = out)
        // one point before the window, so the line reaches the edge
        assertEquals(listOf(400L, 500L, 600L, 700L, 800L, 900L), out.tMs.take(out.count))
        assertEquals(90f, out.rpm[out.count - 1], 0f)
    }

    @Test fun keepsOnlyTheNewest() {
        val h = LineHistory(8)
        for (i in 0..99) h.add(i * 100L, i.toFloat(), null)
        h.read(0, out)
        assertEquals(8, out.count)
        assertEquals(9_900L, out.tMs[7])
        assertTrue(out.load[7].isNaN())
    }

    @Test fun knowsWhenItWentStale() {
        val h = LineHistory(64)
        h.add(1_000, 800f, null); h.read(0, out)
        assertEquals(false, out.stale(1_200))
        assertEquals(true, out.stale(1_500))
    }

    @Test fun knowsWhereNothingWasRecorded() {
        val h = LineHistory(64)
        for (t in listOf(0L, 100L, 5_000L, 5_100L)) h.add(t, 800f, null)
        h.read(0, out, untilMs = 5_050)
        assertEquals(listOf(false, true, false), (0 until out.count).map(out::gapAfter))
    }

    @Test fun thinsOutFastSamples() {
        val h = LineHistory(64)
        for (i in 0..99) h.add(i * 10L, 1f, null)
        h.read(0, out)
        assertTrue("${out.count}", out.count in 30..51)
    }
}
