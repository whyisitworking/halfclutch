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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.cardiag.coach.Remark
import dev.cardiag.live.Flag
import dev.cardiag.recording.DriveShape
import dev.cardiag.ui.PaperColors
import dev.cardiag.ui.Replay
import dev.cardiag.ui.clock
import dev.cardiag.ui.landing
import dev.cardiag.ui.pennant
import dev.cardiag.ui.step
import kotlin.math.roundToInt

/**
 * A past drive's line, where the live car has its last seconds (D66): the whole drive, played in ink and the rest grey,
 * a tick under it at each moment the coach spoke of ([said]), a flag where the user marked one, and a dot at the moment
 * shown. To press or drag along; let go within [nearMs] of a tick, it goes on just before that moment.
 */
@Composable
internal fun WholeLine(replay: Replay, playing: Boolean, shape: DriveShape?, said: List<Remark>, marks: List<Flag>, nearMs: Long, margin: Dp, colors: PaperColors) {
    val length = replay.player.lengthMs
    val ticks by rememberUpdatedState(said)
    // about four steps for each dp, so it is not drawn again for every frame
    val at by remember(replay) { derivedStateOf { (replay.engine.momentMs * STEPS / length) / STEPS.toFloat() } }
    fun go(toMs: Long): Boolean { replay.show(toMs); replay.letGo(); return true }
    Spacer(
        Modifier.fillMaxSize().systemGestureExclusion().pointerInput(replay, nearMs) {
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
            val what = if (said.isEmpty()) "half a minute" else "comment"
            customActions = listOf(
                CustomAccessibilityAction(if (said.isEmpty()) "Forward $what" else "Next $what") { go(step(said, replay.player.positionMs, true, length)) },
                CustomAccessibilityAction(if (said.isEmpty()) "Back $what" else "Previous $what") { go(step(said, replay.player.positionMs, false, length)) },
            )
        }.drawWithCache {
            val edge = margin.toPx()
            val high = size.height
            val rpm = shape?.rpm ?: FloatArray(2)
            fun x(part: Float) = edge + part.coerceIn(0f, 1f) * (size.width - 2 * edge)
            fun y(v: Float) = high - 20.dp.toPx() - ((v - 500) / 3200).coerceIn(0f, 1f) * (high - 34.dp.toPx()).coerceAtLeast(0f)
            fun lineAt(part: Float) = y(rpm[(part.coerceIn(0f, 1f) * rpm.lastIndex).roundToInt()])
            val line = Path().apply { rpm.forEachIndexed { i, v -> val to = x(i / rpm.lastIndex.toFloat()); if (i == 0) moveTo(to, y(v)) else lineTo(to, y(v)) } }
            val stroke = Stroke(2.dp.toPx(), join = StrokeJoin.Round)
            val flags = marks.map { it.tMs / length.toFloat() }
            val cloths = Path().apply { for (f in flags) pennant(x(f), 3.dp.toPx(), 12.dp.toPx(), 10.dp.toPx()) }
            onDrawBehind {
                val pen = x(at)
                clipRect(left = pen) { drawPath(line, colors.rule, style = stroke) }
                clipRect(right = pen) { drawPath(line, colors.ink, style = stroke) }
                for (r in said) {
                    val part = r.momentMs / length.toFloat()
                    drawLine(if (part <= at) colors.ink else colors.soft, Offset(x(part), high - 10.dp.toPx()), Offset(x(part), high - 2.dp.toPx()), 1.5.dp.toPx())
                }
                for (f in flags) drawLine(colors.ink, Offset(x(f), lineAt(f)), Offset(x(f), 3.dp.toPx()), 2.dp.toPx())
                drawPath(cloths, colors.ink)
                drawCircle(colors.ink, 6.dp.toPx(), Offset(pen, lineAt(at)))
            }
        },
    )
}

private const val STEPS = 1_500
