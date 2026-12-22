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

    /** What is left for the engine is the page's, and enough for its whole width on both phones. */
    @Test fun theEnginesRoomComesFromTheWindowAndTheTextSizeAlone() {
        assertEquals(456f, of(844, 1f).engine(), 0f)
        assertEquals(415f, of(844, 2f).engine(), 0f)
        assertEquals(354f, of(640, 1f).engine(), 0f)
        assertTrue(of(640, 1f).engine() >= 332f * 360 / 390)
        assertEquals("the phone's own bars take only what they need more", 844 - 50f - 24 - 332, of(844, 1f).engine(50f to 24f), 0f)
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
