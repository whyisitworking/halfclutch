package dev.cardiag.ui

import kotlin.math.min

/**
 * Every size of every screen, in dp, as docs/design/tighter-top-2026-12-26.html has them (D71, D72). They come from
 * the window and the phone's text size alone, so that nothing said or measured moves or resizes anything. Distances are
 * from letter to letter, and none of them grows with the text: larger text takes from the room round the line, then from the engine.
 * [insetTop] and [insetBottom] are what the phone's own bars take.
 */
internal data class LiveSizes(
    private val heightDp: Float, private val fontScale: Float, private val widthDp: Float = ENGINE_WIDE, private val insetTop: Float = 0f, private val insetBottom: Float = 0f,
) {
    private val small = heightDp < SMALL_BELOW

    /** Above the top bar and below the foot; more where the phone's own bars need it. */
    val top = maxOf(if (small) 12f else 34f, insetTop)
    val foot = maxOf(if (small) 12f else 24f, insetBottom)

    /** The title, on one line, and the line under it. The title grows less than other text, so that every comment fits. */
    val title = min(30 * fontScale, if (small) 33f else 36f)
    val under = min(15 * fontScale, if (small) 20f else 21f)
    val words = CAP * title + UNDER_TITLE + CAP * under
    /** On the buttons in the top bar. */
    val button = min(15 * fontScale, 16f)

    val rowText = min(14 * fontScale, 17f)

    /** The words of a page. */
    val body = 16 * (1 + (fontScale - 1) * .5f)

    /** The line under the engine. */
    val line = if (small) 60f else 84f
    /** Where the engine's usual speeds are drawn in it: that, and not its empty edges, is what stands in the room round it. */
    private val lineTop = line - 14 - .29f * (line - 30)
    private val lineSeen = line - 6 - lineTop

    /** What the top bar, the words, the engine, the line and the row share. */
    private val free = heightDp - top - foot - ROW - BAR - lineSeen

    /** The top of the title's letters, from the top bar's upper edge, on every screen (D72); and of what follows the words. */
    val titleTop = BAR + ABOVE_TITLE
    val content = titleTop + words + NEXT

    /** Between the margins. */
    val wide = widthDp - 2 * MARGIN

    /** Too narrow for the names of both switches at the top. */
    val narrow = widthDp < 352

    /** The upper edge of the words, which reach [ROOM] past their letters, below the top bar. */
    val wordsAt = titleTop - ROOM - BAR_ROOM

    private val scale = min(widthDp / ENGINE_WIDE, (free - words - ABOVE_TITLE - NEXT - 2 * LEAST_ROUND) / ENGINE_SEEN).coerceAtLeast(0f)
    /** Above and below the line: all the room that is left. */
    val round = ((free - words - ABOVE_TITLE - NEXT - ENGINE_SEEN * scale) / 2).coerceAtLeast(0f)

    val engineTop = content - ENGINE_BLANK * scale
    val engine = ENGINE_HIGH * scale
    val lineAt = content + ENGINE_SEEN * scale + round - lineTop

    companion object {
        /** The height of a capital, of the letters' size. */
        const val CAP = .7f
        const val MARGIN = 24f
        /** From the title to the line under it, and from any title in a list to its own. */
        const val UNDER_TITLE = 12f
        /** From the buttons of the top bar to the title. */
        const val ABOVE_TITLE = 26f
        /** From one thing to the next: in a list, and from a title to what follows it. */
        const val NEXT = 36f
        /** The top bar, and how far down its buttons reach. */
        const val BAR_ROOM = 48f
        private const val BAR = 42f
        const val ROW = Pen.ROW

        private const val SMALL_BELOW = 700f
        private const val LEAST_ROUND = 48f
        /** The engine's drawing, how far down in it the engine begins, and how much of its height that takes. */
        private const val ENGINE_WIDE = 390f
        private const val ENGINE_HIGH = 332f
        internal const val ENGINE_BLANK = 7.45f
        private const val ENGINE_SEEN = 311 - ENGINE_BLANK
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
