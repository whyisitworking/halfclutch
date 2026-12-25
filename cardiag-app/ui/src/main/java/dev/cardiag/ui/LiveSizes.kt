package dev.cardiag.ui

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Every size of the live screen, in dp, as docs/design/app-lab-2026-12-22.html has them (D64). They come from the
 * window's height and the phone's text size alone, so that nothing said or measured moves or resizes anything.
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

    private val line = if (small) 60f else 84f
    private val gap = if (small) 0f else 10f

    val rowText = min(14 * fontScale, 17f)

    /** The words between the sentence and the row, away from the car. */
    val body = 16 * grown(.5f)
    val bodyTop = if (small) 8f else 14f
    val bodyFoot = if (small) 10f else 14f

    /**
     * Where the engine and its line stand in the [room] between the sentence's and the row, in a window [width] wide:
     * one group, with 40 % of what is spare above it and 60 % below (the user, 2026-12-22), and never under [ABOVE]
     * above. Where room runs out the line comes nearer, then lower; the engine gives way only in a window too short for
     * all of it.
     */
    fun place(width: Float, room: Float): Placed {
        val engine = ENGINE_HIGH * width / ENGINE_WIDE
        val above = maxOf(ABOVE, (room - engine - gap - line) * .4f)
        val short = maxOf(0f, above + engine + gap + line - room)
        val nearer = min(gap, short)
        val lower = min(line - LEAST_LINE, short - nearer)
        return Placed(above, maxOf(0f, engine - (short - nearer - lower)), gap - nearer, line - lower)
    }

    /** How far the sentence's room moves down over the engine, to end just above it: what is spare there stands over the sentence (the user, 2026-12-25). */
    fun lower(width: Float, room: Float) = place(width, room).above - ABOVE

    /** From the sentence's room down: the space above the engine, the engine, the space under it, and its line's height. */
    data class Placed(val above: Float, val engine: Float, val gap: Float, val line: Float)

    private fun grown(share: Float) = 1 + (fontScale - 1) * share

    private companion object {
        const val SMALL_BELOW = 700f
        /** The engine's drawing. */
        const val ENGINE_WIDE = 390f
        const val ENGINE_HIGH = 332f
        const val ABOVE = 16f
        /** The least the line still says something in. */
        const val LEAST_LINE = 24f
    }
}

/**
 * How much larger than drawn the bar's words are at the phone's text size: as much as the text, while its widest
 * [words] and a [time] with hours fit side by side in [room], and no more than its height allows.
 */
internal fun barScale(fontScale: Float, room: Float, words: Float, time: Float) = minOf(fontScale, 1.5f, room / (words + time))

/** The largest whole size, from [largest] down to 15, at which the words fit; 15 when none does. */
internal inline fun fitted(largest: Float, fits: (Float) -> Boolean): Float {
    var size = largest
    while (size > SMALLEST_WORDS && !fits(size)) size = maxOf(size - 1, SMALLEST_WORDS)
    return size
}

internal const val SMALLEST_WORDS = 15f
