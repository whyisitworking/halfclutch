package dev.cardiag.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * The live screen's one sentence, in a room [sizes] fixes: it starts large and shrinks until it fits, so nothing below
 * it moves. Over the engine it stands [low], at the foot of its room. One that can be tapped ends in a small chevron. Words that arrive while the screen is shown come one after the other, unless animations are off ([still]).
 */
@Composable
internal fun Sentence(words: LiveWords, sizes: LiveSizes, colors: PaperColors, still: Boolean, modifier: Modifier = Modifier, low: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val count = remember(words.sentence) { words.sentence.split(' ').size }
    val whole = WORD_MS + (count - 1) * NEXT_WORD_MS
    val moves = arrivesNow(words, still)
    val passed = remember(words.sentence, words.key) { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(passed) { passed.animateTo(1f, tween(whole, easing = LinearEasing)) }
    val softness by animateFloatAsState(if (words.soft) 1f else 0f, tween(SOFTEN_MS), label = "softness")
    Spacer(
        modifier.fillMaxWidth().height(sizes.words.dp).semantics {
            text = AnnotatedString(words.sentence)
            if (words.announced) liveRegion = LiveRegionMode.Polite
        }.drawWithCache {
            val across = Constraints(maxWidth = size.width.toInt())
            // the last size tried is the one that fits, or the smallest
            lateinit var set: TextLayoutResult
            // the chevron's room is a letter of the last word, so it never stands on a line alone
            val said = AnnotatedString(if (words.tap == null) words.sentence else words.sentence + "\u00A0\uFFFC")
            val chevron = if (words.tap == null) emptyList()
            else listOf(AnnotatedString.Range(Placeholder(.45f.em, 1.em, PlaceholderVerticalAlign.TextCenter), said.length - 1, said.length))
            fitted(sizes.largestWords) {
                set = measurer.measure(said, Type.live.sized(it.dp, this), constraints = across, placeholders = chevron)
                set.size.height <= size.height + 1 && !set.didOverflowWidth
            }
            onDrawBehind {
                val color = lerp(colors.ink, colors.soft, softness)
                translate(top = if (low) (size.height - set.size.height).coerceAtLeast(0f) else 0f) {
                    if (passed.value == 1f) { drawText(set, color); chevron(set, colors.soft) }
                    else arriving(set, color, colors.soft, passed.value * whole)
                }
            }
        },
    )
}

/** Whether [words] are news to someone already looking: what the screen opens with stands there at once. */
@Composable
internal fun arrivesNow(words: LiveWords, still: Boolean): Boolean {
    val first = remember { words.sentence to words.key }
    return words.arrives && !still && first != words.sentence to words.key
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
private const val SOFTEN_MS = 600
private val RISE = 9.dp
