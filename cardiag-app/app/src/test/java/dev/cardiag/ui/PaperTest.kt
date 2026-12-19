package dev.cardiag.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class PaperTest {
    @Test fun dayIsPaperNotWhite() = assertEquals(Color(0xFFECE7DB), Day.paper)

    @Test fun nightValues() {
        assertEquals(Color(0xFF121617), Night.paper)
        assertEquals(Color(0xFFDFE2D8), Night.ink)
        assertEquals(Color(0xFFF0553A), Night.red)
    }

    @Test fun heatGoesFromInkToRed() {
        assertEquals(Day.ink, Day.heat(0f))
        assertEquals(Day.red, Day.heat(1f))
    }

    @Test fun grainIsFaintAndRepeatable() {
        val a = grainPixels(Day.paper, 64)
        val b = grainPixels(Day.paper, 64)
        assertEquals(a.toList(), b.toList())
        // never lighter than the paper, never more than 14 % darker
        a.forEach { p ->
            val red = (p shr 16) and 0xFF
            assert(red in 203..236) { red }
        }
    }
}
