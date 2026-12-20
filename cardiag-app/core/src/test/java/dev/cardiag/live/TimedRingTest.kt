package dev.cardiag.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimedRingTest {
    private fun ring(most: Int, entries: Int) = TimedRing(most, 1).apply { for (i in 0 until entries) { add(i * 10L); set(0, size - 1, i.toFloat()) } }

    @Test fun growsWithoutForgetting() {
        val r = ring(most = 5_000, entries = 5_000)
        assertEquals(5_000, r.size)
        for (i in 0 until 5_000) { assertEquals(i * 10L, r.time(i)); assertEquals(i.toFloat(), r.value(0, i), 0f) }
    }

    @Test fun onceFullTheOldestGives() {
        val r = ring(most = 300, entries = 1_000)
        assertEquals(300, r.size)
        assertEquals(7_000L, r.time(0)); assertEquals(9_990L, r.newest); assertEquals(999f, r.value(0, 299), 0f)
    }

    @Test fun findsAMoment() {
        for (r in listOf(ring(500, 100), ring(100, 100))) {
            assertEquals(0, r.before(0)); assertEquals(1, r.upTo(0))
            assertEquals(50, r.before(500)); assertEquals(51, r.upTo(500)); assertEquals(51, r.upTo(509))
            assertEquals(100, r.upTo(Long.MAX_VALUE)); assertEquals(0, r.upTo(-1))
        }
        assertEquals("in a full one the count is of what is left", 100, ring(300, 1_000).before(8_000))
    }

    @Test fun anEmptyOne() {
        val r = ring(10, 0)
        assertNull(r.newest); assertEquals(0, r.upTo(5))
        r.add(5); r.clear()
        assertEquals(0, r.size)
    }
}
