package dev.cardiag.ui

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Every size of the live screen, in dp, as docs/design/app-lab-2026-12-22.html has them (D64). They come from the
 * window's height and the phone's text size alone, so that nothing said or measured moves or resizes anything; the
 * engine takes what is left.
 */
internal data class LiveSizes(private val heightDp: Float, private val fontScale: Float) {
    private val small = heightDp < SMALL_BELOW

    val margin = if (small) 18f else 22f
    /** At least this much above the caption and below the row; more where the phone's own bars need it. */
    val top = if (small) 16f else 34f
    val foot = if (small) 16f else 22f

    val caption = 48f
    val captionText = min(15 * fontScale, 21f)

    /** The sentence's room: two lines, or three of large text. */
    val words = ((if (small) 64 else 74) * grown(.55f)).roundToInt().toFloat()
    val largestWords = min(30 * fontScale, if (small) 36f else 42f)

    val line = if (small) 60f else 84f
    val lineTop = if (small) 0f else 10f
    val lineFoot = if (small) 10f else 44f

    val rowText = min(14 * fontScale, 17f)

    /** The words between the sentence and the row, away from the car. */
    val body = 16 * grown(.5f)
    val bodyTop = if (small) 8f else 14f
    val bodyFoot = if (small) 10f else 14f

    /** What is left for the engine in a window with [barsDp] of the phone's own at its top and foot. */
    fun engine(barsDp: Pair<Float, Float> = 0f to 0f) =
        heightDp - maxOf(top, barsDp.first) - caption - words - lineTop - line - lineFoot - Pen.ROW - maxOf(foot, barsDp.second)

    private fun grown(share: Float) = 1 + (fontScale - 1) * share

    private companion object { const val SMALL_BELOW = 700f }
}

/** The largest whole size, from [largest] down to 15, at which the words fit; 15 when none does. */
internal inline fun fitted(largest: Float, fits: (Float) -> Boolean): Float {
    var size = largest
    while (size > SMALLEST_WORDS && !fits(size)) size = maxOf(size - 1, SMALLEST_WORDS)
    return size
}

internal const val SMALLEST_WORDS = 15f
