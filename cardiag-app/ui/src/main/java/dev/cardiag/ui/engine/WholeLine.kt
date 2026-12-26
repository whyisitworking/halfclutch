package dev.cardiag.ui.engine

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.cardiag.coach.Dot
import dev.cardiag.coach.Remark
import dev.cardiag.coach.Verdict
import dev.cardiag.live.Flag
import dev.cardiag.recording.DriveShape
import dev.cardiag.ui.PaperColors
import dev.cardiag.ui.Replay
import dev.cardiag.ui.clock
import dev.cardiag.ui.landing
import dev.cardiag.ui.pennant
import dev.cardiag.ui.placeOf
import dev.cardiag.ui.rememberThing
import dev.cardiag.ui.lineKey
import dev.cardiag.ui.DriveLine
import dev.cardiag.ui.FAR
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A past drive's line, where the live car has its last seconds (D66): the whole drive, played in ink and the rest grey,
 * over it what went well and under it what did not (D76), and on it, only around the moment shown, what was fine: there are
 * so many of those that they would hide the line. A flag where the user marked a moment, and a dot in ink at the one shown.
 * To press or drag along; let go within [nearMs] of one the coach spoke of ([said]), it goes on just before that moment.
 */
@Composable
internal fun WholeLine(replay: Replay, playing: Boolean, shape: DriveShape?, said: List<Remark>, dots: List<Dot>, marks: List<Flag>, nearMs: Long, margin: Dp, colors: PaperColors) {
    val length = replay.player.lengthMs
    val ticks by rememberUpdatedState(said)
    // about four steps for each dp, so it is not drawn again for every frame
    val at by remember(replay) { derivedStateOf { (replay.engine.momentMs * STEPS / length) / STEPS.toFloat() } }
    fun go(toMs: Long): Boolean { replay.show(toMs); replay.letGo(); return true }
    val thing = rememberThing(lineKey(replay.player.drive), shape?.let { DriveLine(it.rpm, margin.value, foot = 20f, less = 34f, thick = 2f, colors.ink, colors.rule) { at } }, far = FAR)
    Spacer(
        Modifier.fillMaxSize().placeOf(thing).systemGestureExclusion().pointerInput(replay, nearMs) {
            awaitEachGesture {
                val edge = margin.toPx()
                fun time(x: Float) = ((x - edge) / (size.width - 2 * edge) * length).toLong().coerceIn(0, length)
                val down = awaitFirstDown()
                var last = time(down.position.x)
                replay.show(last)
                try {
                    horizontalDrag(down.id) { last = time(it.position.x); replay.show(last); it.consume() }
                } finally {
                    go(landing(ticks, last, nearMs))
                }
            }
        }.clearAndSetSemantics {
            contentDescription = "Place in the drive"
            // a time that changes every second would be read out every second
            stateDescription = if (playing) "Playing" else "${clock(replay.player.positionMs)} of ${clock(length)}"
            progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
            setProgress { go((it * length).toLong()) }
        }.drawWithCache {
            val edge = margin.toPx()
            val high = size.height
            val rpm = shape?.rpm?.let(::evened) ?: FloatArray(2)
            fun x(part: Float) = edge + part.coerceIn(0f, 1f) * (size.width - 2 * edge)
            fun y(v: Float) = high - 20.dp.toPx() - risen(v) * (high - 34.dp.toPx()).coerceAtLeast(0f)
            fun lineAt(part: Float) = y(rpm[(part.coerceIn(0f, 1f) * rpm.lastIndex).roundToInt()])
            val line = Path().apply { rpm.forEachIndexed { i, v -> val to = x(i / rpm.lastIndex.toFloat()); if (i == 0) moveTo(to, y(v)) else lineTo(to, y(v)) } }
            val stroke = Stroke(2.dp.toPx(), join = StrokeJoin.Round)
            val flags = marks.map { it.tMs / length.toFloat() }
            val cloths = Path().apply { for (f in flags) pennant(x(f), 3.dp.toPx(), 12.dp.toPx(), 10.dp.toPx()) }
            val marked = dots.sortedBy { it.verdict != Verdict.FINE }
            onDrawBehind {
                val pen = x(at)
                if (thing?.away != true) {
                    clipRect(left = pen) { drawPath(line, colors.rule, style = stroke) }
                    clipRect(right = pen) { drawPath(line, colors.ink, style = stroke) }
                }
                for (d in marked) {
                    val part = d.tMs / length.toFloat()
                    val near = if (d.verdict == Verdict.FINE) ((NEAR_S - abs(part - at) * length / 1000) / FADES_S).coerceIn(0f, 1f) else 1f
                    if (near == 0f) continue
                    val off = when (d.verdict) { Verdict.BAD -> 12.dp; Verdict.FINE -> 0.dp; else -> (-12).dp }
                    drawCircle(colors.of(d.verdict), (if (d.verdict == Verdict.FINE) 2.6f else 4.2f).dp.toPx(), Offset(x(part), lineAt(part) + off.toPx()), near * if (part <= at) 1f else TO_COME)
                }
                for (f in flags) drawLine(colors.ink, Offset(x(f), lineAt(f)), Offset(x(f), 3.dp.toPx()), 2.dp.toPx())
                drawPath(cloths, colors.ink)
                drawCircle(colors.ink, 6.dp.toPx(), Offset(pen, lineAt(at)))
            }
        },
    )
}

private const val STEPS = 1_500
/** How near the moment shown the fine ones are seen, in s, and over how much of it they fade; and how much of what is yet to come. */
private const val NEAR_S = 45f
private const val FADES_S = 20f
private const val TO_COME = .38f
