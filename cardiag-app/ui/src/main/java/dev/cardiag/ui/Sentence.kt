package dev.cardiag.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * What a screen says (D71): the title, on one line, over the line under it. Its letters begin [ROOM] below its top edge,
 * so that a finger finds it. A title too long for the line comes smaller, and nothing below it moves. One that can be
 * tapped ends in a small chevron. Words that arrive while the screen is shown come one after the other, unless
 * animations are off ([still]); a title that leaves fades.
 */
@Composable
internal fun Sentence(words: LiveWords, sizes: LiveSizes, colors: PaperColors, still: Boolean, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val last = remember { arrayOf(words) }
    val leaves = words.title.isEmpty()
    if (!leaves) last[0] = words
    val shown = last[0]
    val here by animateFloatAsState(if (leaves) 0f else 1f, if (leaves) tween(TITLE_LEAVES_MS) else snap(), label = "title")
    val count = remember(shown.title) { shown.title.split(' ').size }
    val whole = WORD_MS + (count - 1) * NEXT_WORD_MS
    val moves = arrivesNow(words, still)
    val passed = remember(shown.title, shown.key) { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(passed) { passed.animateTo(1f, tween(whole, easing = LinearEasing)) }
    Spacer(
        modifier.fillMaxWidth().height((sizes.words + 2 * ROOM).dp).semantics {
            text = AnnotatedString("${words.title} ${words.under}".trim())
            if (words.announced) liveRegion = LiveRegionMode.Polite
        }.drawWithCache {
            val across = Constraints(maxWidth = size.width.toInt())
            // the last size tried is the one that fits, or the smallest
            lateinit var set: TextLayoutResult
            // the chevron's room is a letter of the last word, so it never stands on a line alone
            val said = AnnotatedString(if (shown.tap == null) shown.title else shown.title + "\u00A0\uFFFC")
            val chevron = if (shown.tap == null) emptyList()
            else listOf(AnnotatedString.Range(Placeholder(.45f.em, 1.em, PlaceholderVerticalAlign.TextCenter), said.length - 1, said.length))
            fitted(sizes.title) {
                set = measurer.measure(said, Type.live.sized(it.dp, this), softWrap = false, placeholders = chevron)
                set.size.width <= size.width
            }
            val under = measurer.measure(words.under, Type.live.sized(sizes.under.dp, this), TextOverflow.Ellipsis, maxLines = 1, constraints = across)
            // both stand on their own line of letters, whatever size the title came to
            val foot = (ROOM + LiveSizes.CAP * sizes.title).dp.toPx()
            val underAt = Offset(0f, (ROOM + sizes.words).dp.toPx() - under.firstBaseline)
            onDrawBehind {
                val ms = passed.value * whole
                translate(top = foot - set.firstBaseline) {
                    if (passed.value == 1f) { drawText(set, colors.ink, alpha = here); chevron(set, colors.soft, here) }
                    else arriving(set, colors.ink, colors.soft, ms)
                }
                drawText(under, colors.soft, underAt, alpha = if (passed.value == 1f) 1f else COMES.transform((ms / WORD_MS).coerceIn(0f, 1f)))
            }
        },
    )
}

/** Whether [words] are news to someone already looking: what the screen opens with stands there at once. */
@Composable
internal fun arrivesNow(words: LiveWords, still: Boolean): Boolean {
    val first = remember { words.title to words.key }
    return words.arrives && !still && first != words.title to words.key
}

/** The words of [set] [ms] after the first began to come: each fades in as it rises a little into its place. */
private fun DrawScope.arriving(set: TextLayoutResult, color: Color, soft: Color, ms: Float) {
    val text = set.layoutInput.text.text
    var from = 0
    var word = 0
    while (from < text.length) {
        val to = text.indexOf(' ', from).let { if (it < 0) text.length else it }
        val k = COMES.transform(((ms - word * NEXT_WORD_MS) / WORD_MS).coerceIn(0f, 1f))
        if (k > 0 && to > from) {
            val line = set.getLineForOffset(from)
            val left = set.getBoundingBox(from).left - 1
            val right = set.getBoundingBox(to - 1).right + 1
            translate(top = (1 - k) * RISE.toPx()) {
                clipRect(left, set.getLineTop(line), right, set.getLineBottom(line)) { drawText(set, color, alpha = k) }
                if (to == text.length) chevron(set, soft, k)
            }
        }
        from = to + 1
        word++
    }
}

/** After the last word of a sentence that can be tapped. */
private fun DrawScope.chevron(set: TextLayoutResult, color: Color, alpha: Float = 1f) {
    val room = set.placeholderRects.firstOrNull() ?: return
    val high = room.height * .22f
    val right = room.right - room.width * .15f
    val mark = Path().apply { moveTo(right - high, room.center.y - high); lineTo(right, room.center.y); lineTo(right - high, room.center.y + high) }
    drawPath(mark, color, alpha, Stroke(room.height * .09f))
}

/** Quick, then gently into place: how everything comes on the live screen. */
internal val COMES = CubicBezierEasing(.05f, .7f, .1f, 1f)
private const val WORD_MS = 340
private const val NEXT_WORD_MS = 70
private const val TITLE_LEAVES_MS = 600
/** Above and below the letters, for the finger. */
internal const val ROOM = 12f
private val RISE = 9.dp
