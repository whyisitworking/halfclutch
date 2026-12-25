package dev.cardiag.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperTest {
    /** Text stays readable in every state (WCAG AA, 4.5 to 1, for the small text). */
    @Test fun smallTextCanBeRead() {
        fun light(c: Color): Double {
            fun part(v: Float) = if (v <= .04045f) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4)
            return .2126 * part(c.red) + .7152 * part(c.green) + .0722 * part(c.blue)
        }
        for (p in listOf(Day, Night)) {
            val (a, b) = listOf(light(p.soft), light(p.paper)).sortedDescending()
            assertTrue("$p ${(a + .05) / (b + .05)}", (a + .05) / (b + .05) >= 4.5)
        }
    }
}
