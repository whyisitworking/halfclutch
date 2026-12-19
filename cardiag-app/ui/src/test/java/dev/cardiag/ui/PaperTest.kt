package dev.cardiag.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperTest {
    private var alive = 0f
    private var hot = 0f
    private val inks = Inks(PaperRange(DayAsleep, Day), { alive }, { hot })

    @Test fun wakesFromGreyToColour() {
        assertEquals(DayAsleep.paper, inks.paper); assertEquals(DayAsleep.ink, inks.ink)
        alive = 1f
        assertEquals(Day.paper, inks.paper); assertEquals(Day.red, inks.red)
    }

    @Test fun thePaperWarmsALittleAndTheNumberFully() {
        alive = 1f; hot = 1f
        assertEquals(Day.red, inks.heated)
        assertTrue(inks.paper.green < Day.paper.green && inks.paper.green > .8f)
    }

    /** Text stays readable in every state (WCAG AA, 4.5 to 1, for the small text). */
    @Test fun smallTextCanBeRead() {
        fun light(c: Color): Double {
            fun part(v: Float) = if (v <= .04045f) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4)
            return .2126 * part(c.red) + .7152 * part(c.green) + .0722 * part(c.blue)
        }
        for (p in listOf(Day, Night, DayAsleep, NightAsleep)) {
            val (a, b) = listOf(light(p.soft), light(p.paper)).sortedDescending()
            assertTrue("$p ${(a + .05) / (b + .05)}", (a + .05) / (b + .05) >= 4.5)
        }
    }
}
