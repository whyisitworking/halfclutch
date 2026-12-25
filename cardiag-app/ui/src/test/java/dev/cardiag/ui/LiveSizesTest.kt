package dev.cardiag.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sizes of docs/design/app-lab-2026-12-22.html, on its two phones (390 x 844 and 360 x 640) at its three text sizes. */
class LiveSizesTest {
    private fun of(height: Int, font: Float) = LiveSizes(height.toFloat(), font)

    @Test fun theRoomForTheSentence() {
        assertEquals(listOf(74f, 86f, 115f), listOf(1f, 1.3f, 2f).map { of(844, it).words })
        assertEquals(listOf(64f, 75f, 99f), listOf(1f, 1.3f, 2f).map { of(640, it).words })
        assertEquals(listOf(30f, 39f, 42f), listOf(1f, 1.3f, 2f).map { of(844, it).largestWords })
        assertEquals(36f, of(640, 2f).largestWords, 0f)
        assertTrue("two lines at the first size", 2 * 1.2f * of(844, 1f).largestWords <= of(844, 1f).words)
    }

    private fun place(height: Int, font: Float, width: Float) = of(height, font).run { place(width, height - top - caption - words - Pen.ROW - foot) }

    /** The engine and its line are one group: of what is left round it 40 % is above and 60 % below (the user, 2026-12-22). */
    @Test fun theEngineSitsAboveTheMiddle() {
        val room = 844 - 34 - 48 - 74 - 72 - 22f
        val p = place(844, 1f, 390f)
        assertEquals("the whole width", 332f, p.engine, .01f)
        assertEquals("the page's distance and line", 10f to 84f, p.gap to p.line)
        val spare = room - 332 - 10 - 84
        assertEquals(spare * .4f, p.above, .01f)
        assertEquals("the sentence ends 16 dp above it (the user, 2026-12-25)", p.above - 16, of(844, 1f).lower(390f, room), .01f)
        assertEquals(spare * .6f, room - p.above - p.engine - p.gap - p.line, .01f)
    }

    /** Where room runs out the line comes nearer and lower first; the engine keeps its size and its 16 dp. */
    @Test fun theLineGivesWayBeforeTheEngine() {
        for (font in listOf(1f, 1.3f, 2f)) place(640, font, 360f).let {
            assertEquals("engine at $font", 332f * 360 / 390, it.engine, .01f)
            assertTrue("above at $font", it.above >= 16f)
            assertTrue("never up at $font", of(640, font).run { lower(360f, 640 - top - caption - words - Pen.ROW - foot) } >= 0f)
            assertTrue("line at $font", it.line >= 24f)
        }
        val tight = of(844, 1f).place(390f, 332 + 16 + 5 + 84f)
        assertEquals("the distance first", Triple(16f, 5f, 84f), Triple(tight.above, tight.gap, tight.line))
        val tighter = of(844, 1f).place(390f, 332 + 16 + 50f)
        assertEquals("then the line's height", Triple(332f, 0f, 50f), Triple(tighter.engine, tighter.gap, tighter.line))
        val split = of(844, 1f).place(390f, 200f)
        assertEquals("a window too short for it all", 200f, split.above + split.engine + split.gap + split.line, .01f)
        assertTrue(of(300, 1f).place(390f, 10f).engine >= 0)
    }

    /** The bar's words grow with the text size until the words and a time with hours would meet. */
    @Test fun theBarsWordsGrowWhileTheyFit() {
        assertEquals(1f, barScale(1f, room = 290f, words = 118f, time = 65f), 0f)
        assertEquals(1.3f, barScale(1.3f, room = 290f, words = 118f, time = 65f), 0f)
        assertEquals("never higher than the bar", 1.5f, barScale(2f, room = 900f, words = 118f, time = 65f), 0f)
        assertEquals("a narrow phone", 1f, barScale(2f, room = 183f, words = 118f, time = 65f), .001f)
        assertEquals("smaller text stays smaller", .85f, barScale(.85f, room = 290f, words = 118f, time = 65f), 0f)
    }

    @Test fun smallWordsStopGrowing() {
        assertEquals(15f to 14f, of(844, 1f).run { captionText to rowText })
        assertEquals(21f to 17f, of(844, 2f).run { captionText to rowText })
        assertEquals(16f to 24f, of(844, 1f).body to of(844, 2f).body)
    }

    @Test fun theSentenceShrinksUntilItFits() {
        assertEquals("it fits at once", 30f, fitted(30f) { true }, 0f)
        assertEquals("the largest that fits", 23f, fitted(30f) { it <= 23.4f }, 0f)
        assertEquals("never under 15", 15f, fitted(30f) { false }, 0f)
        assertEquals("nor past it from a broken size", 15f, fitted(25.5f) { false }, 0f)
    }
}
