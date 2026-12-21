package dev.cardiag.ui.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class PaperFeedTest {
    private val scale = 3.692f

    /** If lines round to pixels one by one, the gaps between them keep changing and the rows flicker. */
    @Test fun linesKeepTheirDistanceWhileThePaperMoves() {
        val start = 987_654_321L
        val ticks = List(80) { start - it * 60L }
        val gaps = (0..400).map { frame ->
            val now = start + frame * 1000L / 60
            ticks.map { (PaperFeed.x(it, now, scale, 370f) * scale) }.zipWithNext { a, b -> (a - b).roundToInt() }
        }
        assertEquals(1, gaps.toSet().size)
    }

    @Test fun movesAtTheApprovedSpeed() {
        val now = 987_654_321L
        assertEquals(360f, PaperFeed.x(now, now, scale, 360f), 0f)
        assertTrue(abs(360f - 62f - PaperFeed.x(now - 1_000, now, scale, 360f)) < .3f)
    }
}
