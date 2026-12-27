package dev.cardiag.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sizes of docs/design/tighter-top-2026-12-26.html, on its two phones at its three text sizes. */
class LiveSizesTest {
    private fun big(font: Float) = LiveSizes(844f, font, 390f)
    private fun small(font: Float) = LiveSizes(640f, font, 360f)
    private val fonts = listOf(1f, 1.3f, 2f)

    /** The title close under the top bar and what follows close under the title, whatever the phone and its text size (D72). */
    @Test fun theTitleStandsCloseToBoth() {
        for (f in fonts) for (s in listOf(big(f), small(f))) {
            assertEquals("to the title, from the bar's buttons", 26f, s.titleTop - 42, 0f)
            assertEquals("to a page's content", 36f, s.content - s.titleTop - s.words, .01f)
            assertEquals("the car a little below", 14f, s.carTop - s.content, .01f)
            assertTrue("its touch room is clear of the bar", s.wordsAt >= 0)
        }
    }

    /** From the words down: the car, its view's name, the line and the row, never one over the other. */
    @Test fun everythingHasItsPlace() {
        for (f in fonts) for ((s, high) in listOf(big(f) to 844f, small(f) to 640f)) {
            assertTrue("the name is clear of the car at $f", s.nameAt >= s.carTop + s.car + 12 - .01f)
            assertTrue("the line only touches the name's foot", s.lineAt >= s.nameAt + s.nameHigh - 2 - .01f)
            assertTrue("the row is clear at $f", s.lineAt + s.line <= high - s.top - s.foot - LiveSizes.ROW - 24 + .01f)
            assertTrue("the car stays large at $f: ${s.car}", s.car >= 230)
        }
        // as the web demo has them
        big(1f).let { assertEquals(listOf(346f, 24f, 18f), listOf(it.car, it.nameAt - it.carTop - it.car, it.lineAt - it.nameAt)) }
        assertEquals("larger text takes from the room round the line first", big(1f).car, big(2f).car, 0f)
        assertTrue("and on a small phone from the car", small(2f).car < small(1f).car)
    }

    @Test fun thePhonesOwnBarsAreKeptClear() {
        LiveSizes(844f, 1f, 390f, insetTop = 50f, insetBottom = 48f).let {
            assertEquals(50f to 48f, it.top to it.foot)
            assertTrue(it.lineAt + it.line <= 844 - 50 - 48 - LiveSizes.ROW)
        }
    }

    /** A small phone whose own bars take 24 above and 48 below. */
    @Test fun theCarStaysLargeUnderThePhonesBars() {
        for (f in fonts) LiveSizes(640f, f, 360f, insetTop = 24f, insetBottom = 48f).let { assertTrue("${it.car} at $f", it.car >= 210) }
    }

    /** Half a split screen: a car too small to read is left out with its name, and the line never runs under the row. */
    @Test fun aWindowTooShortForItAll() {
        for (high in 280..640 step 4) for (f in fonts) for (inset in listOf(0f, 24f, 48f)) LiveSizes(high.toFloat(), f, 390f, insetBottom = inset).let {
            val where = "$high high at $f over $inset"
            assertTrue("$where: ${it.car}", it.car == 0f || it.car >= 80)
            assertTrue(where, it.lineAt + it.line <= high - it.top - it.foot - LiveSizes.ROW + .01f)
        }
        assertEquals(0f, LiveSizes(300f, 1f, 390f).car, 0f)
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
        assertEquals(Triple(15f, 15f, 14f), big(1f).run { Triple(under, button, rowText) })
        assertEquals(Triple(21f, 16f, 17f), big(2f).run { Triple(under, button, rowText) })
        assertEquals("and so does the title", listOf(36f, 33f), listOf(big(2f), small(2f)).map { it.title })
        assertEquals(16f to 24f, big(1f).body to big(2f).body)
    }

    @Test fun theSentenceShrinksUntilItFits() {
        assertEquals("it fits at once", 30f, fitted(30f) { true }, 0f)
        assertEquals("the largest that fits", 23f, fitted(30f) { it <= 23.4f }, 0f)
        assertEquals("never under 15", 15f, fitted(30f) { false }, 0f)
        assertEquals("nor past it from a broken size", 15f, fitted(25.5f) { false }, 0f)
    }
}
