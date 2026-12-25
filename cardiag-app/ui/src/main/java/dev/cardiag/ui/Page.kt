package dev.cardiag.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// What every screen but the scans' is made of (D66): a caption with the way back and the coach's one switch, a
// sentence, what stands under it, and a bar at the foot. The live screen and a past drive have the engine between them.

/** The paper and the margins a screen stands in. */
@Composable
internal fun Paper(sizes: LiveSizes, colors: PaperColors, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().drawBehind { drawRect(colors.paper) }) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets(top = sizes.top.dp, bottom = sizes.foot.dp)))) { content() }
}

/** What the sentence is about; before it the way [back], and at the right, where the coach can speak, its switch, which is [coach]. */
@Composable
internal fun CaptionRow(caption: String, coach: Boolean?, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions, back: String? = null) {
    Row(Modifier.fillMaxWidth().height(sizes.caption.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (back != null) Box(Modifier.width(38.dp).absoluteOffset(x = (-7).dp).requiredSize(48.dp).pressable(onClick = actions::back), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_back), back, colorFilter = ColorFilter.tint(colors.ink))
        }
        Words(caption, Type.liveCaption.sized(sizes.captionText.dp), Modifier.weight(1f), maxLines = 1) { colors.soft }
        if (coach != null) CoachSwitch(coach, sizes, colors, actions::coach)
    }
}

/** The coach's one switch, the same in the same corner wherever it can speak (D66). */
@Composable
private fun CoachSwitch(on: Boolean, sizes: LiveSizes, colors: PaperColors, change: (Boolean) -> Unit) {
    val k by animateFloatAsState(if (on) 1f else 0f, tween(180, easing = COMES), label = "switch")
    Row(
        Modifier.fillMaxHeight().toggleable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Switch, onValueChange = change),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) {
        Words("Coach", Type.live.sized(sizes.captionText.dp), maxLines = 1) { lerp(colors.soft, colors.ink, k) }
        Spacer(Modifier.size(42.dp, 24.dp).drawBehind {
            val line = 2.dp.toPx()
            val round = CornerRadius(size.height / 2)
            val ink = lerp(colors.soft, colors.ink, k)
            drawRoundRect(colors.ink, cornerRadius = round, alpha = k)
            drawRoundRect(ink, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius((size.height - line) / 2), Stroke(line))
            drawCircle(lerp(colors.soft, colors.paper, k), 8.dp.toPx(), Offset((12 + 18 * k).dp.toPx(), size.height / 2))
        })
    }
}

/** A screen without the engine: [caption] and [sentence], then its [body], which scrolls, and a [bar] if it has one. */
@Composable
internal fun Page(
    caption: String, sentence: String, back: String, actions: ScreenActions, coach: Boolean? = null, bar: List<BarButton> = emptyList(),
    body: LazyListScope.(LiveSizes, PaperColors) -> Unit,
) {
    val colors = paperColors()
    val sizes = rememberLiveSizes()
    Paper(sizes, colors) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = sizes.margin.dp)) {
                CaptionRow(caption, coach, sizes, colors, actions, back)
                Sentence(LiveWords(caption, sentence), sizes, colors, still = true, Modifier.semantics { heading() })
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(top = sizes.bodyTop.dp, bottom = sizes.bodyFoot.dp), contentPadding = PaddingValues(horizontal = sizes.margin.dp)) { body(sizes, colors) }
            if (bar.isNotEmpty()) PageBar(bar, colors, Modifier.padding(horizontal = sizes.margin.dp))
        }
    }
}

/** One button of a page's bar; one that is [aside] is the smaller, before the main one. */
internal class BarButton(val label: String, val aside: Boolean = false, val enabled: Boolean = true, val onClick: () -> Unit)

/** The solid bar at the foot, as high as the one of a drive, with one button or two. */
@Composable
private fun PageBar(buttons: List<BarButton>, colors: PaperColors, modifier: Modifier) = Row(
    modifier.fillMaxWidth().height(Pen.ROW.dp).drawBehind { drawRoundRect(colors.ink, cornerRadius = CornerRadius(4.dp.toPx())) },
) {
    for (b in buttons) Box(
        Modifier.weight(if (b.aside) .38f else if (buttons.size > 1) .62f else 1f).fillMaxHeight().pressable(b.enabled, onClick = b.onClick).drawBehind {
            if (b.aside) drawRect(colors.paper, Offset(size.width - 1.dp.toPx(), 16.dp.toPx()), Size(1.dp.toPx(), 40.dp.toPx()), alpha = .35f)
        }.padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Words(b.label, Type.live.copy(textAlign = TextAlign.Center).sized((if (b.aside) 16 else 19).dp), maxLines = 2) { colors.paper } }
}

/** The rules around the lines of a list: ink above the [first], and a grey one below each, unless it is [open] and goes on. */
internal fun Modifier.ruled(colors: PaperColors, first: Boolean = false, open: Boolean = false) = drawBehind {
    val rule = 1.dp.toPx()
    if (first) drawRect(colors.ink, size = size.copy(height = rule))
    if (!open) drawRect(colors.rule, Offset(0f, size.height - rule), size.copy(height = rule))
}

/**
 * A line of a list: a [title] with what is known of it under it, and [right] of it a length or a count. One that does
 * not work yet has its title [dimmed]; the [chosen] one has a check mark. [below] goes on under the words.
 */
@Composable
internal fun Item(
    title: String, line: String?, sizes: LiveSizes, colors: PaperColors, modifier: Modifier = Modifier, dimmed: Boolean = false, first: Boolean = false,
    right: String? = null, chosen: Boolean = false, below: @Composable () -> Unit = {},
) = Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.ruled(colors, first).padding(vertical = 13.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Words(title, Type.live.sized((sizes.body * 1.06f).dp), Modifier.alpha(if (dimmed) OFF else 1f)) { colors.ink }
            line?.let { Words(it, Type.liveBody.sized((sizes.body * SMALL).dp)) { colors.soft } }
        }
        right?.let { Words(it, Type.live.sized(sizes.body.dp), maxLines = 1) { colors.ink } }
        if (chosen) Image(painterResource(R.drawable.ic_check), "Chosen", Modifier.align(Alignment.CenterVertically).size(20.dp), colorFilter = ColorFilter.tint(colors.ink))
    }
    below()
}

/** A heading over a part of a page. */
@Composable
internal fun Heading(text: String, sizes: LiveSizes, colors: PaperColors, first: Boolean = false) =
    Words(text, Type.live.sized(sizes.body.dp), Modifier.padding(top = if (first) 0.dp else 22.dp, bottom = 6.dp).semantics { heading() }) { colors.ink }

/** Plain words in a page. */
@Composable
internal fun Plain(text: String, sizes: LiveSizes, color: Color, modifier: Modifier = Modifier) = Words(text, Type.liveBody.sized(sizes.body.dp), modifier) { color }

/** The grey lines, beside the others. */
internal const val SMALL = .94f
