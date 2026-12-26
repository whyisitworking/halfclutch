package dev.cardiag.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.cardiag.ui.engine.evened
import dev.cardiag.ui.engine.risen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlin.math.pow

// What two screens have in common goes along from one to the other (D73): the name that was pressed grows into the next
// page's title, a title shrinks into the name of the way back, and a drive's line moves to its place there. All else
// fades and drifts (Drift.kt). The two are found by their key, and drawn over both screens while they are on their way.

/** One thing on one screen that may be [away], on its way from or to another; whoever draws it here then leaves it out. */
internal class Thing(val key: String, private val far: Float, private val way: Way) {
    var at: LayoutCoordinates? = null
    var looks: Looks? = null
    var away by mutableStateOf(false)

    /** Its top left corner on [root], where it stands once its screen has stopped drifting; null while it is nowhere. */
    fun corner(root: LayoutCoordinates, density: Density): Offset? {
        val here = at?.takeIf { it.isAttached } ?: return null
        return root.localPositionOf(here, Offset.Zero) - Offset(way.shift(far) * density.density, 0f)
    }
}

internal sealed interface Looks

/**
 * [words] of one line, [size] dp large. [foot] is how far below the thing's top its letters stand, in dp, or null as the
 * text itself has it; words that must be [fitted] come smaller where they are too long.
 */
internal class Letters(val words: String, val size: Float, val color: Color, val foot: Float? = null, val fitted: Boolean = false) : Looks

/** A drive's line of [rpm], [edge] dp from both sides, [foot] dp above the thing's bottom and [less] dp lower than the thing. [rest] is the colour of what has not been played, after [played]. */
internal class DriveLine(val rpm: FloatArray, val edge: Float, val foot: Float, val less: Float, val thick: Float, val ink: Color, val rest: Color, val played: () -> Float = { 0f }) : Looks

/** What is called [key] on this screen, drawn as [looks] and drifting from [far] with it. Null where no screen gives way to another. */
@Composable
internal fun rememberThing(key: String?, looks: Looks?, far: Float = 0f): Thing? {
    val way = LocalWay.current
    if (way == null || key == null) return null
    val thing = remember(way, key) { Thing(key, far, way) }
    SideEffect { thing.looks = looks }
    DisposableEffect(thing) {
        way.things[key] = thing
        onDispose { if (way.things[key] === thing) way.things.remove(key) }
    }
    return thing
}

/** Says where [thing] is, for one that leaves out by itself what is away. */
internal fun Modifier.placeOf(thing: Thing?) = if (thing == null) this else onPlaced { thing.at = it }

/** The whole of [thing] stands here. */
internal fun Modifier.carried(thing: Thing?) = if (thing == null) this else placeOf(thing).drawWithContent { if (!thing.away) drawContent() }

internal val LocalCrossing = staticCompositionLocalOf<Crossing?> { null }

@Composable
internal fun rememberCrossing(still: Boolean): Crossing {
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(scope, measurer, density, still) { Crossing(scope, measurer, density, still) }
}

/** Carries what two screens have in common from the one to the other, unless animations are off ([still]). On the screen's thread only. */
internal class Crossing(private val scope: CoroutineScope, private val measurer: TextMeasurer, private val density: Density, val still: Boolean) {
    private var root: LayoutCoordinates? = null
    private var here: Way? = null
    private var before: Way? = null
    private var job: Job? = null
    private var carries by mutableStateOf<List<Carry>>(emptyList())
    /** The part of its time that has passed. */
    private val passed = Animatable(0f)

    /** While a finger leads: the part of its time that things are to be on their way (D75). */
    private var led by mutableStateOf<Float?>(null)

    private val way get() = CROSSES.transform(passed.value)

    /** The screen [way] comes, in place of the one before it. */
    fun to(way: Way) {
        val from = here
        if (from === way) return
        here = way
        if (from == null || still) return
        job?.cancel()
        job = scope.launch {
            // by the next frame the new screen has been laid out; the old one still stands
            withFrameNanos { }
            val were = carries.associate { it.to.key to it.at(this@Crossing.way, moved(it)) }
            val next = way.things.values.mapNotNull { to -> from.things[to.key]?.let { carry(it, to, were[to.key]) } }
            carries.forEach { it.away(false) }
            next.forEach { it.away(true) }
            passed.snapTo(0f)
            carries = next
            snapshotFlow { led }.takeWhile { it != null }.collect { passed.snapTo(it!!.coerceIn(0f, 1f)) }
            passed.animateTo(1f, tween(((1 - passed.value) * CROSSES_MS).toInt(), easing = LinearEasing))
            land()
        }
    }

    /** A finger has things [part] of their time on their way, from the screen that is there now. */
    fun lead(part: Float) {
        if (led == null) before = here
        led = part
    }

    /** The finger is gone: they go on by themselves. */
    fun letGo() { led = null }

    /** The screen before stays after all: what was led away from it is back. */
    fun stay() {
        if (led == null) return
        job?.cancel()
        led = null
        here = before
        land()
    }

    private fun land() {
        carries.forEach { it.away(false) }
        carries = emptyList()
    }

    /** From where [from] stands, or where it was on its way [before], to [to]. */
    private fun carry(from: Thing, to: Thing, before: Spot?): Carry? {
        val a = spot(from) ?: return null
        val b = spot(to) ?: return null
        return if (a.text == null != (b.text == null)) null else Carry(from, to, before ?: a, b, to.corner(root ?: return null, density) ?: return null)
    }

    private fun moved(carry: Carry) = carry.moved(root?.let { carry.to.corner(it, density) })

    private fun spot(thing: Thing): Spot? {
        val root = root?.takeIf { it.isAttached } ?: return null
        val corner = thing.corner(root, density) ?: return null
        val room = thing.at!!.size
        fun px(dp: Float) = dp * density.density
        return when (val looks = thing.looks) {
            null -> null
            is Letters -> {
                fun set(size: Float) = measurer.measure(looks.words, Type.live.sized(size.dp, density), softWrap = false, maxLines = 1)
                val size = if (looks.fitted) fitted(looks.size) { set(it).size.width <= room.width } else looks.size
                val text = set(size)
                // a name on two lines is not one thing to carry
                if (looks.foot == null && room.height > text.size.height * 1.5f) null
                else Spot(corner.x, corner.y + (looks.foot?.let(::px) ?: text.firstBaseline), size, size, looks.color, text = text, set = size)
            }
            is DriveLine -> Spot(
                corner.x + px(looks.edge), corner.y + room.height - px(looks.foot), room.width - 2 * px(looks.edge), (room.height - px(looks.less)).coerceAtLeast(0f),
                looks.rest, looks.ink, px(looks.thick), looks.played(), line = unit(looks.rpm),
            )
        }
    }

    /** A drive's line one wide and one high, standing on nothing. */
    private fun unit(rpm: FloatArray) = Path().apply {
        evened(rpm).let { v -> v.forEachIndexed { i, it -> val x = i / v.lastIndex.coerceAtLeast(1).toFloat(); if (i == 0) moveTo(x, -risen(it)) else lineTo(x, -risen(it)) } }
    }

    val modifier = Modifier.onPlaced { root = it }.drawWithContent {
        drawContent()
        for (c in carries) c.draw(this, way, moved(c))
    }
}

/**
 * Where a thing stands and how it looks. Letters stand on ([x], [y]) and are [high] dp large; a line is [wide] by [high]
 * px, [thick], in [ink] as far as it has [played]. [color] is the letters', or the line's after that. [text] was laid out
 * at [set] dp.
 */
private class Spot(
    val x: Float, val y: Float, val wide: Float, val high: Float, val color: Color, val ink: Color = color, val thick: Float = 0f, val played: Float = 0f,
    val text: TextLayoutResult? = null, val line: Path? = null, val set: Float = high,
)

/** One thing on its way [from] one screen [to] another, where its corner was [end] when it left. */
private class Carry(private val from: Thing, val to: Thing, private val a: Spot, private val b: Spot, private val end: Offset) {
    private val drawn = Path()
    private val fit = Matrix()

    fun away(yes: Boolean) { from.away = yes; to.away = yes }

    /** Where it is once [k] of the way is done; where it goes may have [moved] by then, with a list. */
    fun at(k: Float, moved: Offset) = Spot(
        lerp(a.x, b.x + moved.x, k), lerp(a.y, b.y + moved.y, k), lerp(a.wide, b.wide, k), lerp(a.high, b.high, k), mix(a.color, b.color, k), b.ink, lerp(a.thick, b.thick, k),
        maxOf(a.played, b.played), b.text, b.line, b.set,
    )

    /** How far the place it goes to, now at [corner], has moved since it left. */
    fun moved(corner: Offset?) = if (corner == null) Offset.Zero else corner - end

    fun draw(scope: DrawScope, k: Float, moved: Offset) = with(scope) {
        val now = at(k, moved)
        val text = now.text
        val line = now.line
        if (text != null) {
            // a name written shorter there gives way to it, the one gone before the other comes: a finger may stop half way
            val same = a.text!!.layoutInput.text == text.layoutInput.text
            if (!same) letters(a.text, now, a.set, (1 - 2 * k).coerceAtLeast(0f))
            letters(text, now, now.set, if (same) 1f else (2 * k - 1).coerceAtLeast(0f))
        } else if (line != null) {
            fit.values[Matrix.ScaleX] = now.wide
            fit.values[Matrix.ScaleY] = now.high
            fit.values[Matrix.TranslateX] = now.x
            fit.values[Matrix.TranslateY] = now.y
            drawn.reset()
            drawn.addPath(line)
            drawn.transform(fit)
            val stroke = Stroke(now.thick, join = StrokeJoin.Round)
            val pen = now.x + now.played * now.wide
            clipRect(left = pen.coerceAtLeast(0f)) { drawPath(drawn, now.color, style = stroke) }
            if (now.played > 0) clipRect(right = pen) { drawPath(drawn, now.ink, style = stroke) }
        }
    }

    private fun DrawScope.letters(text: TextLayoutResult, now: Spot, size: Float, alpha: Float) = withTransform({
        translate(now.x, now.y)
        scale(now.high / size, now.high / size, Offset.Zero)
    }) { drawText(text, now.color, Offset(0f, -text.firstBaseline), alpha) }
}

internal const val CROSSES_MS = 360
/** Most of the way while the old screen fades, so that it has arrived when the new one can be read. */
private val CROSSES = Easing { 1 - (1 - it).pow(4) }
