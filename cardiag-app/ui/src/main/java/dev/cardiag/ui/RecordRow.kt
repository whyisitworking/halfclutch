package dev.cardiag.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.cardiag.recording.RecorderState
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.cos

/**
 * The foot of the live screen (D64): Scan, History, Coach and Record, which opens into the bar with Stop at the left,
 * Mark moment in all the rest, and the time and the light at the right. The recorder alone says which it is, so a
 * recording that begins or ends for any reason moves the same way, and one already going is open at once. [Pen] says
 * how it looks at each point of the way; its progress is read only while drawing. [pulse] is the time of the light, in s.
 */
@Composable
internal fun RecordRow(
    state: RecorderState, can: Can, mark: State<MarkWords>, time: State<Long>, pulse: () -> Float,
    sizes: LiveSizes, colors: PaperColors, still: Boolean, actions: ScreenActions, modifier: Modifier = Modifier,
) = BoxWithConstraints(modifier.fillMaxWidth().height(Pen.ROW.dp)) {
    val width = maxWidth.value
    val recording = state.recording
    val pen = remember(still) { Pen(still) }
    val progress = remember { Animatable(if (recording) 1f else 0f) }
    LaunchedEffect(recording, pen) {
        val to = if (recording) 1f else 0f
        // the plain fade is no movement, so it is kept where the phone cuts every animation to nothing
        withContext(if (still) InFull else EmptyCoroutineContext) {
            progress.animateTo(to, tween(pen.millis(progress.value, to), easing = LinearEasing))
        }
    }
    val settled = settled(recording)
    val rowTaps by remember(recording, settled) { derivedStateOf { Pen.rowTakesTaps(recording, progress.value, settled) } }
    val barTaps by remember(recording, settled) { derivedStateOf { Pen.barTakesTaps(recording, progress.value, settled) } }

    @Composable
    fun Icon(i: Int, name: String, allowed: Boolean, @DrawableRes icon: Int?, onClick: () -> Unit) = Column(
        Modifier.absoluteOffset(x = (Pen.iconX(i, width) - ICON / 2).dp).size(ICON.dp, Pen.ROW.dp)
            .then(if (rowTaps) Modifier.pressable(allowed, onClick = onClick) else Modifier.semantics { hideFromAccessibility() })
            .graphicsLayer {
                val gone = pen.gone(i, progress.value, width)
                alpha = (1 - gone) * if (allowed) 1f else OFF
                if (!still) translationY = gone * 8.dp.toPx()
            },
        Arrangement.spacedBy(7.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        if (icon != null) Image(painterResource(icon), null, colorFilter = ColorFilter.tint(colors.ink)) else Spacer(Modifier.size(24.dp))
        Words(name, Type.liveCaption.sized(sizes.rowText.dp), maxLines = 1) { colors.ink }
    }
    Icon(0, "Scan", can.scan, R.drawable.ic_scan, actions::openScan)
    Icon(1, "History", true, R.drawable.ic_history, actions::openDrives)
    Icon(2, "Coach", can.coach, R.drawable.ic_coach) { actions.openSheet(Sheet.Coach) }
    Icon(Pen.RECORD, "Record", can.record, null, actions::record)

    Spacer(Modifier.fillMaxSize().drawBehind { bar(pen, progress.value, width, colors) })
    // before the rest of the bar, as it is read
    if (barTaps) Box(Modifier.size(Pen.ROW.dp).pressable(onClick = actions::stopRecording).semantics { contentDescription = "Stop recording" })
    val text = rememberBarText(width)
    Mark(mark, text, time, Modifier.absolutePadding(left = MARK_LEFT.dp).fillMaxSize(), barTaps, { pen.markAlpha(progress.value) }, colors, actions)
    Time(time, state.paused, barTaps, text, colors, Modifier.align(AbsoluteAlignment.CenterRight).absolutePadding(right = TIME_RIGHT.dp).graphicsLayer { alpha = pen.timeAlpha(progress.value) })
    Spacer(Modifier.fillMaxSize().drawBehind {
        val lit = if (state.paused) PAUSED_LIGHT else if (still) 1f else .55f + .45f * cos(pulse() * 3.2f)
        signs(pen, progress.value, width, colors, record = if (can.record) 1f else OFF, light = lit)
    })
}

/** Whether the row or the bar has stood as it is for [Pen.SETTLES_MS] of real time; what the screen opens with has. */
@Composable
private fun settled(recording: Boolean): Boolean {
    val last = remember { booleanArrayOf(recording) }
    val settled = remember(recording) { mutableStateOf(last[0] == recording).also { last[0] = recording } }
    LaunchedEffect(settled) { if (!settled.value) { delay(Pen.SETTLES_MS); settled.value = true } }
    return settled.value
}

/** The bar's words at the phone's text size, in dp, and how wide the time is without and with its hours. */
private class BarText(val scale: Float, private val short: Float, private val long: Float) {
    fun timeWidth(ms: Long) = (if (ms < 3_600_000) short else long) * scale
}

@Composable
private fun rememberBarText(width: Float): BarText {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, density, width) {
        fun wide(text: String, style: TextStyle, size: Float) = measurer.measure(text, style.sized(size.dp, density)).size.width / density.density
        val words = listOf(markWords(paused = false, listening = false, told = null), markWords(paused = true, listening = false, told = null), markWords(paused = false, listening = true, told = null))
            .maxOf { maxOf(wide(it.label, Type.live, LABEL), wide(it.hint.orEmpty(), Type.liveCaption, HINT)) }
        val long = wide("0:00:00", Type.liveTime, TIME)
        BarText(barScale(density.fontScale, width - MARK_LEFT - TIME_RIGHT - APART, words, long), wide("00:00", Type.liveTime, TIME), long)
    }
}

@Composable
private fun Mark(words: State<MarkWords>, text: BarText, time: State<Long>, modifier: Modifier, taps: Boolean, shown: () -> Float, colors: PaperColors, actions: ScreenActions) {
    val heldMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val now = words.value
    val taken by remember(text) { derivedStateOf { text.timeWidth(time.value) } }
    Column(
        modifier.then(
            if (taps) Modifier.pressable(enabled = now.pressable, holdLabel = "mark it and say what happened", onHold = { actions.markAndListen(heldMs) }, onClick = actions::mark)
            else Modifier.semantics { hideFromAccessibility() },
        ).semantics { if (now.hint == null) liveRegion = LiveRegionMode.Polite }.graphicsLayer { alpha = shown() }.absolutePadding(right = (TIME_RIGHT + taken).dp),
        Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Notice(now.label, LABEL * text.scale, colors)
        now.hint?.let { Words(it, Type.liveCaption.sized((HINT * text.scale).dp).copy(textAlign = TextAlign.Center), maxLines = 1) { colors.paper } }
    }
}

/** The larger words in the middle of the bar; the longest of them come smaller rather than cut. */
@Composable
private fun Notice(words: String, size: Float, colors: PaperColors) = BasicText(
    words, style = Type.live.sized(size.dp).copy(textAlign = TextAlign.Center), maxLines = 1, color = { colors.paper },
    autoSize = with(LocalDensity.current) { TextAutoSize.StepBased((size / 2).dp.toSp(), size.dp.toSp(), .5f.dp.toSp()) },
)

/** On its own, because it is rebuilt every second. */
@Composable
private fun Time(ms: State<Long>, paused: Boolean, read: Boolean, text: BarText, colors: PaperColors, modifier: Modifier) {
    val shown by ms.part(::clock)
    val spoken by ms.part { spokenTime(paused, it) }
    Words(shown, Type.liveTime.sized((TIME * text.scale).dp), modifier.clearAndSetSemantics { if (read) contentDescription = spoken }, maxLines = 1) { colors.paper }
}

/** The line the dot draws, which swells into the bar. */
private fun DrawScope.bar(pen: Pen, p: Float, width: Float, colors: PaperColors) {
    val alpha = pen.inkAlpha(p)
    if (alpha == 0f) return
    val left = pen.inkLeft(p, width).dp.toPx()
    val high = pen.inkHeight(p).dp.toPx()
    drawRoundRect(colors.ink, Offset(left, size.height - high), Size(size.width - left, high), CornerRadius(minOf(4.dp.toPx(), high / 2)), alpha = alpha)
}

/** What moves over the row and the bar: Record's ring, the dot that becomes Stop, and the light that comes at the right. */
private fun DrawScope.signs(pen: Pen, p: Float, width: Float, colors: PaperColors, record: Float, light: Float) = scale(density, Offset.Zero) {
    val right = width - 24
    val middle = Pen.ROW / 2
    val ring = pen.ringAlpha(p) * record
    if (ring > 0) drawCircle(colors.ink, 12f, Offset(right, Pen.RECORD_Y), ring, Stroke(2f))
    val shown = pen.timeAlpha(p)
    if (shown > 0) {
        drawRect(colors.paper, Offset(72f, 16f), Size(1f, 40f), shown * .35f)
        drawCircle(colors.red, 7f, Offset(right, middle), if (p > .98f) light else shown)
    }
    val square = pen.square(p)
    val side = 14 + 6 * square
    val dot = pen.dotAlpha(p) * record.coerceAtLeast(p)
    if (dot > 0) drawRoundRect(
        mix(colors.red, colors.paper, square), Offset(pen.dotX(p, width) - side / 2, pen.dotY(p) - side / 2), Size(side, side),
        CornerRadius(side * (.5f - .38f * square)), alpha = dot.coerceAtMost(1f),
    )
    val stop = pen.stopAlpha(p)
    if (stop > 0) drawRoundRect(colors.paper, Offset(Pen.STOP_X - 10, middle - 10), Size(20f, 20f), CornerRadius(2f), alpha = stop)
}

/** Animations at their own length, whatever the phone's settings. */
private object InFull : MotionDurationScale { override val scaleFactor = 1f }

private const val ICON = 64f

// the bar, from left to right: Stop, Mark moment, the time, the light
private const val MARK_LEFT = 73f
private const val TIME_RIGHT = 42f
/** The least between the words and the time. */
private const val APART = 10f
private const val LABEL = 19f
private const val HINT = 13f
private const val TIME = 24f
/** How much can be seen of the name of what does nothing now. */
internal const val OFF = .35f
private const val PAUSED_LIGHT = .35f
