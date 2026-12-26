package dev.cardiag.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.cardiag.coach.CoachMode

// What every screen is made of (D66, D71): a bar at its top, a title with a line under it, what stands below, and a bar
// at the foot. The title stands close to the bar above it and to what follows (D72), which begins where the engine does (D74). The live screen and a past drive
// have the engine in the middle.

/** The paper and the margins a screen stands in, clear of the phone's own bars, but for one that goes on [underTop], under the upper one. */
@Composable
internal fun Paper(sizes: LiveSizes, colors: PaperColors, underTop: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().drawBehind { drawRect(colors.paper) }) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(top = if (underTop) 0.dp else sizes.top.dp, bottom = sizes.foot.dp), content = content)
}

/** The way back: to the page called [name], or as [label] says it aloud. Its name comes from that page's title, by [key] (Carried.kt). */
internal class Back(val name: String, val label: String = "Back to $name", val key: String = name)

/** What the main screen is called above the pages it leads to. */
internal const val HOME = "Home"

/**
 * The bar at the top of every screen, always as high. A page has the way [back] and the name of where it leads, so that
 * nobody forgets where they came from. The main screen has its two switches, [auto] and [coach]; a past drive being
 * played has the [coach]'s too. Null leaves one out.
 */
@Composable
internal fun TopBar(sizes: LiveSizes, colors: PaperColors, actions: ScreenActions, back: Back? = null, auto: Boolean? = null, coach: CoachMode? = null, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(LiveSizes.BAR_ROOM.dp).padding(horizontal = LiveSizes.MARGIN.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (back != null) {
            Box(Modifier.width(38.dp).absoluteOffset(x = (-7).dp).requiredSize(48.dp).pressable(onClick = actions::back), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_back), back.label, colorFilter = ColorFilter.tint(colors.ink))
            }
            Words(back.name, Type.live.sized(sizes.button.dp), Modifier.weight(1f).carried(rememberThing(back.key, Letters(back.name, sizes.button, colors.soft))), maxLines = 1) { colors.soft }
        }
        // where both do not fit whole, the longer name is cut short, as drawn
        if (auto != null) TopButton(
            "Auto-record", "${if (sizes.narrow) "Auto-rec" else "Auto-record"} ${if (auto) "on" else "off"}", if (auto) "on" else "off", auto, sizes, colors,
            Modifier.toggleable(auto, remember { MutableInteractionSource() }, indication = null, role = Role.Switch, onValueChange = actions::autoRecord),
        ) { recordMark(auto, colors) }
        if (back == null) Spacer(Modifier.weight(1f))
        if (coach != null) {
            val mark = painterResource(coach.icon)
            val on = coach != CoachMode.PASSIVE
            TopButton(
                "Coach", coach.title, coach.title, on, sizes, colors,
                Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "change to ${coach.next().title.lowercase()}", role = Role.Button) { actions.coach(coach.next()) },
            ) { with(mark) { draw(size, colorFilter = ColorFilter.tint(if (on) colors.ink else colors.soft)) } }
        }
        end()
    }
}

/** The mode's picture, on the button and on the coach's page. */
internal val CoachMode.icon @DrawableRes get() = when (this) { CoachMode.FEEDBACK -> R.drawable.ic_coach; CoachMode.POLISH -> R.drawable.ic_polish; CoachMode.PASSIVE -> R.drawable.ic_notes }

/** A button of the top bar that says how things stand, in its word and its face: softly filled while [on], a faint outline while off (D73). */
@Composable
private fun TopButton(name: String, written: String, stands: String, on: Boolean, sizes: LiveSizes, colors: PaperColors, press: Modifier, mark: DrawScope.() -> Unit) = Box(
    Modifier.fillMaxHeight().then(press).semantics(mergeDescendants = true) { contentDescription = name; stateDescription = stands }, contentAlignment = Alignment.Center,
) {
    Row(
        Modifier.height(36.dp).topButton(on, colors).padding(horizontal = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Spacer(Modifier.size(20.dp).drawBehind(mark))
        Words(written, Type.live.sized(sizes.button.dp), Modifier.clearAndSetSemantics {}, maxLines = 1) { if (on) colors.ink else colors.soft }
    }
}

/** Softly filled while [on], a faint outline while not. */
internal fun Modifier.topButton(on: Boolean, colors: PaperColors) = drawBehind {
    val corner = CornerRadius(4.dp.toPx())
    val line = 1.5.dp.toPx()
    if (on) drawRoundRect(mix(colors.paper, colors.ink, .09f), cornerRadius = corner)
    else drawRoundRect(mix(colors.paper, colors.ink, .24f), Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, Stroke(line))
}

/** Record's own ring, with its red dot when drives record themselves. */
private fun DrawScope.recordMark(on: Boolean, colors: PaperColors) {
    drawCircle(if (on) colors.ink else colors.soft, 8.dp.toPx(), style = Stroke(2.dp.toPx()))
    if (on) drawCircle(colors.red, 4.5.dp.toPx())
}

/**
 * A screen without the engine: its [title], at the height of every other, over what it is about, [under] it; from where
 * the engine begins on the others, the [body] (D74), whose first thing has [blank] dp of its own above what is seen of it;
 * and a [bar], or whatever else stands at its [foot]. All but the bars scrolls, and fades out under the top bar.
 * It scrolls back up when what is said under the title is [news]. The title comes from what was pressed to open it, by
 * [key] (Carried.kt).
 */
@Composable
internal fun Page(
    title: String, back: Back, actions: ScreenActions, under: String? = null, news: Boolean = false, bar: List<BarButton> = emptyList(),
    end: @Composable (LiveSizes, PaperColors) -> Unit = { _, _ -> }, foot: (@Composable (Inks) -> Unit)? = null, key: String = title,
    blank: @Composable (LiveSizes) -> Float = { above(it.body * LEAD, 1.2f) },
    body: LazyListScope.(LiveSizes, PaperColors) -> Unit,
) {
    val colors = paperColors()
    val sizes = rememberLiveSizes()
    val side = LiveSizes.MARGIN.dp
    val list = rememberLazyListState()
    LaunchedEffect(news) { if (news) list.animateScrollToItem(0) }
    Paper(sizes, colors, underTop = true) {
        Box(Modifier.fillMaxWidth().weight(1f).semantics { isTraversalGroup = true }) {
            LazyColumn(Modifier.fillMaxSize().drift(), list, contentPadding = PaddingValues(start = side, end = side, top = (sizes.top + LiveSizes.BAR_ROOM + sizes.wordsAt).dp, bottom = 24.dp)) {
                item("title") { PageWords(title, under, news, key, blank(sizes), sizes, colors) }
                body(sizes, colors)
            }
            // read first, though it lies over the list
            Box(Modifier.semantics { isTraversalGroup = true; traversalIndex = -1f }.topShade(sizes, colors, list).padding(top = sizes.top.dp)) { TopBar(sizes, colors, actions, back) { end(sizes, colors) } }
        }
        if (bar.isNotEmpty()) PageBar(bar, colors, Modifier.padding(horizontal = side))
        else if (foot != null) Box(Modifier.padding(horizontal = side)) { foot(remember(colors) { Inks(colors) }) }
    }
}

/**
 * A page's title and what stands [under] it. The body begins where the engine would, whatever empty room of these or of
 * its own overlaps; lower only where the line under the title takes more than one.
 */
@Composable
private fun PageWords(title: String, under: String?, news: Boolean, key: String, blank: Float, sizes: LiveSizes, colors: PaperColors) {
    val own = above(sizes.under, UNDER_LINE)
    Layout({
        Sentence(LiveWords(title, "", announced = false), sizes, colors, still = true, Modifier.drift(8f, within = FAR)
            .carried(rememberThing(key, Letters(title, sizes.title, colors.ink, foot = ROOM + LiveSizes.CAP * sizes.title, fitted = true), far = 8f)).semantics { heading() })
        if (under != null) Words(under, Type.liveBody.copy(lineHeight = UNDER_LINE.em).sized(sizes.under.dp), Modifier.semantics { if (news) liveRegion = LiveRegionMode.Polite }) { colors.ink }
    }) { parts, room ->
        val loose = room.copy(minHeight = 0)
        val set = parts.map { it.measure(loose) }
        val line = set.getOrNull(1)
        val lineAt = (ROOM + LiveSizes.CAP * sizes.title + LiveSizes.UNDER_TITLE - own).dp.roundToPx()
        val foot = if (line == null) (ROOM + sizes.words).dp.roundToPx() else lineAt + line.height - own.dp.roundToPx()
        layout(room.maxWidth, (foot + (LiveSizes.NEXT - blank).dp.roundToPx()).coerceAtLeast(0)) {
            set[0].place(0, 0)
            line?.place(0, lineAt)
        }
    }
}

/**
 * Behind the top bar of a page: the paper itself, so that nothing of it is seen but the [list] fading out as it goes under
 * (D74). What lies under the bar cannot be pressed.
 */
private fun Modifier.topShade(sizes: LiveSizes, colors: PaperColors, list: LazyListState) = pointerInput(Unit) {}.drawWithCache {
    val solid = (sizes.top + LiveSizes.BAR_ROOM).dp.toPx() - SHADE_ABOVE.toPx()
    val foot = solid + SHADE_FADES.toPx()
    val shade = Brush.verticalGradient(*SHADE.map { (at, alpha) -> at to colors.paper.copy(alpha = alpha) }.toTypedArray(), startY = solid, endY = foot)
    onDrawBehind {
        val k = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / SHADE_COMES.toPx()).coerceIn(0f, 1f)
        if (k > 0) drawRect(shade, Offset.Zero, Size(size.width, foot), alpha = k)
    }
}

/** Slow at both ends, so that no edge is seen. */
private val SHADE = listOf(0f to 1f, .25f to .9f, .5f to .55f, .75f to .18f, 1f to 0f)
private val SHADE_ABOVE = 6.dp
private val SHADE_FADES = 36.dp
/** Scrolled this far, it is all there. */
private val SHADE_COMES = 24.dp
private const val UNDER_LINE = 1.35f

/** The same for a [style] that has its own size, in sp. */
@Composable
internal fun above(style: TextStyle) = LocalDensity.current.fontScale * above(style.fontSize.value, style.lineHeight.value / style.fontSize.value)

/** Empty room above the letters of a line [size] dp large in lines [height] times as high, and as much below them. */
internal fun above(size: Float, height: Float) = (height - LiveSizes.CAP) / 2 * size

/** A title in a list is this much larger than other words. */
internal const val LEAD = 1.06f

/** One button of a page's bar, the main one. One with an [icon] shows only that, small, before it; while [busy] it comes and goes. */
internal class BarButton(val label: String, @param:DrawableRes val icon: Int? = null, val enabled: Boolean = true, val busy: Boolean = false, val onClick: () -> Unit)

/** The solid bar at the foot, as high as the one of a drive. */
@Composable
private fun PageBar(buttons: List<BarButton>, colors: PaperColors, modifier: Modifier) = Row(
    modifier.fillMaxWidth().height(LiveSizes.ROW.dp).drawBehind { drawRoundRect(colors.ink, cornerRadius = CornerRadius(4.dp.toPx())) },
) {
    for (b in buttons) if (b.icon == null) Box(Modifier.weight(1f).fillMaxHeight().pressable(b.enabled, onClick = b.onClick).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Words(b.label, Type.live.copy(textAlign = TextAlign.Center).sized(19.dp), maxLines = 2) { colors.paper }
    } else Box(
        Modifier.size(LiveSizes.ROW.dp).semantics { if (b.busy) stateDescription = "Packing" }.pressable(b.enabled, onClick = b.onClick).drawBehind {
            drawRect(colors.paper, Offset(size.width - 1.dp.toPx(), 16.dp.toPx()), Size(1.dp.toPx(), 40.dp.toPx()), alpha = .35f)
        },
        contentAlignment = Alignment.Center,
    ) {
        val pulse = if (b.busy) rememberInfiniteTransition(label = "busy").animateFloat(1f, .3f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "busy") else null
        Image(painterResource(b.icon), b.label, Modifier.size(24.dp).graphicsLayer { alpha = pulse?.value ?: 1f }, colorFilter = ColorFilter.tint(colors.paper))
    }
}

/** The room above and below each thing in a list: with its letters' own, [LiveSizes.NEXT] from one to the next. */
internal val BETWEEN = 14.dp
/** From a title in a list to its line, beside the letters' own room. */
internal val TO_LINE = 3.dp

/**
 * A thing in a list: a [title] with what is known of it under it, and [right] of it a length or a count. One that does
 * not work yet has its title [dimmed]; the [chosen] one has a check mark. [below] goes on under the words. Only the room
 * between them keeps two apart (D71). With a [key], the title goes along to the page it opens (Carried.kt).
 */
@Composable
internal fun Item(
    title: String, line: String?, sizes: LiveSizes, colors: PaperColors, modifier: Modifier = Modifier, dimmed: Boolean = false, first: Boolean = false,
    right: String? = null, chosen: Boolean = false, key: String? = null, below: @Composable () -> Unit = {},
) = Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(top = if (first) 0.dp else BETWEEN, bottom = BETWEEN)) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            val size = sizes.body * LEAD
            Words(title, Type.live.sized(size.dp), Modifier.alpha(if (dimmed) OFF else 1f).carried(rememberThing(key, Letters(title, size, colors.ink), far = FAR))) { colors.ink }
            line?.let { Words(it, Type.liveBody.sized((sizes.body * SMALL).dp), Modifier.padding(top = TO_LINE)) { colors.soft } }
        }
        right?.let { Words(it, Type.live.sized(sizes.body.dp), maxLines = 1) { colors.ink } }
        if (chosen) Image(painterResource(R.drawable.ic_check), "Chosen", Modifier.align(Alignment.CenterVertically).size(20.dp), colorFilter = ColorFilter.tint(colors.ink))
    }
    below()
}

/** A heading over a part of a page. */
@Composable
internal fun Heading(text: String, sizes: LiveSizes, colors: PaperColors) =
    Words(text, Type.live.sized(sizes.body.dp), Modifier.padding(top = BETWEEN, bottom = 4.dp).semantics { heading() }) { colors.ink }

/** Plain words in a page. */
@Composable
internal fun Plain(text: String, sizes: LiveSizes, color: Color, modifier: Modifier = Modifier) = Words(text, Type.liveBody.sized(sizes.body.dp), modifier) { color }

/** The grey lines, beside the others. */
internal const val SMALL = .94f
