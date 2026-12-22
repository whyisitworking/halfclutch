package dev.cardiag.ui

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How Record opens into the bar and closes again (D64, the Pen of docs/design/live-lab-2026-12-22.html, formula by
 * formula): the red dot leaves Record and draws a line to the left along the foot of the row, each icon goes as it
 * passes, the line swells up into the bar, and the dot becomes Stop. Everything follows from one progress, 0 the row
 * and 1 the bar, so a change of mind goes back from wherever it is. Lengths are dp from the row's top left corner, in
 * a row [ROW] high. [still], for people who turned animations off, only fades.
 */
internal class Pen(private val still: Boolean) {
    /** How long it takes [from] one progress [to] the end it goes to. */
    fun millis(from: Float, to: Float): Int = ((if (still) FADE_MS else if (to > from) OPEN_MS else CLOSE_MS) * abs(to - from)).roundToInt()

    fun dotX(p: Float, width: Float) = lerp(width - EDGE, STOP_X, if (still) 0f else part(p, 0f, .5f))

    fun dotY(p: Float) = when {
        still -> RECORD_Y
        p < .5f -> lerp(RECORD_Y, LINE_Y, late(p / .18f))
        else -> lerp(LINE_Y, ROW / 2, swell(p))
    }

    /** The line, then the bar: it stands on the foot of the row and ends at the right. */
    fun inkHeight(p: Float) = if (still) ROW else lerp(LINE, ROW, swell(p))

    fun inkLeft(p: Float, width: Float) = when { still -> 0f; p < .5f -> dotX(p, width); else -> lerp(STOP_X, 0f, swell(p)) }

    fun inkAlpha(p: Float) = if (still) smooth(p) else unit(p / .04f)

    /** How far icon [i] of the row, counted from the left, has gone. */
    fun gone(i: Int, p: Float, width: Float) = when {
        still -> smooth(p)
        i == RECORD -> unit(p / .16f)
        else -> unit((iconX(i, width) - dotX(p, width) + 30) / 44)
    }

    /** From the round red dot (0) to the square of Stop (1). */
    fun square(p: Float) = if (still) 0f else part(p, .5f, .72f)

    fun dotAlpha(p: Float) = if (still) 1 - smooth(p) else 1f

    /** Stop drawn by itself, where no dot becomes it. */
    fun stopAlpha(p: Float) = if (still) smooth(p) else 0f

    fun ringAlpha(p: Float) = if (still) 1 - smooth(p) else 1 - unit(p / .12f)

    /** The time, the light and the line beside Stop. */
    fun timeAlpha(p: Float) = if (still) smooth(p) else part(p, .64f, .86f)

    fun markAlpha(p: Float) = if (still) smooth(p) else part(p, .68f, .9f)

    private fun swell(p: Float) = late((p - .46f) / .34f)

    companion object {
        const val OPEN_MS = 680
        const val CLOSE_MS = OPEN_MS * 3 / 4
        const val FADE_MS = 160

        /** The row and the bar are this high. */
        const val ROW = 72f
        /** The middle of the first and the last icon from the edges, and of Stop, the light and Record's dot. */
        private const val EDGE = 24f
        const val STOP_X = 36f
        const val RECORD_Y = 26f
        private const val LINE_Y = 66f
        private const val LINE = 3f
        /** The place of Record in the row. */
        const val RECORD = 3

        fun iconX(i: Int, width: Float) = EDGE + (width - 2 * EDGE) * i / RECORD

        /** The row can be pressed only while it is whole. */
        fun rowTakesTaps(recording: Boolean, p: Float, settled: Boolean) = settled && !recording && p <= .02f

        /** The bar can be pressed only once it is open: a double tap on Record neither stops nor marks. */
        fun barTakesTaps(recording: Boolean, p: Float, settled: Boolean) = settled && recording && p > .9f

        /**
         * And neither can be until a recording has begun or ended this long ago (settled): the phone
         * may play animations faster or not at all, but a finger taps twice as fast as ever.
         */
        const val SETTLES_MS = 600L

        private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
        private fun unit(x: Float) = x.coerceIn(0f, 1f)
        private fun smooth(x: Float) = unit(x).let { it * it * (3 - 2 * it) }
        private fun part(p: Float, from: Float, to: Float) = smooth((p - from) / (to - from))
        /** Fast, then slowly to its end. */
        private fun late(x: Float) = 1 - (1 - unit(x)).pow(4)
    }
}
