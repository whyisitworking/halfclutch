package dev.cardiag.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class PaperTest {
    @Test fun dayIsPaperNotWhite() = assertEquals(Color(0xFFF3EFE6), Day.paper)

    @Test fun nightValues() {
        assertEquals(Color(0xFF121617), Night.paper)
        assertEquals(Color(0xFFDFE2D8), Night.ink)
        assertEquals(Color(0xFFF0553A), Night.red)
    }

    @Test fun heatGoesFromInkToRed() {
        assertEquals(Day.ink, Day.heat(0f))
        assertEquals(Day.red, Day.heat(1f))
    }
}
