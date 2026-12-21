package dev.cardiag.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RowMakerTest {
    @Test fun averagesATenthOfASecond() {
        val rows = RowMaker()
        rows.add(0, floatArrayOf(1f, 0f, 9f), 3)
        assertNull(rows.rowAt(1_000))
        rows.add(0, floatArrayOf(3f, 0f, 10f), 3)
        assertEquals("2.000,0.000,9.500,,,,", rows.rowAt(1_100))
        assertEquals(listOf(2f, 0f, 9.5f), rows.values.take(3))
        assertTrue(rows.values.drop(3).all { it.isNaN() })
        assertNull(rows.rowAt(1_150))
    }

    @Test fun neverUsesADecimalComma() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val rows = RowMaker(); rows.rowAt(0); rows.add(6, floatArrayOf(1013.25f), 1)
            assertEquals(",,,,,,1013.250", rows.rowAt(100))
        } finally { Locale.setDefault(before) }
    }
}
