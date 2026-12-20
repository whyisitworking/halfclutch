package dev.cardiag.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import dev.cardiag.recording.DriveShape
import dev.cardiag.ui.engine.EngineMotion

/**
 * The whole drive as one line, red where the engine worked hard. Its points are worked out once for each size. What
 * lies after [played], a part of the whole that is read while drawing, is faint.
 */
internal fun Modifier.driveLine(shape: DriveShape?, inks: Inks, played: () -> Float = { 1f }) = drawWithCache {
    val across = size.width / 346f
    val down = size.height / 52f
    val points = shape?.rpm?.mapIndexed { i, rpm -> Offset(i * 1.505f * across, (50 - (rpm / 78).coerceAtMost(49f)) * down) }.orEmpty()
    val colors = shape?.effort?.map { mix(inks.range.awake.ink, inks.range.awake.red, EngineMotion.smooth((it * 100 - 10) / 45)) }.orEmpty()
    onDrawBehind {
        val until = played() * points.lastIndex
        val faint = inks.range.awake.rule
        for (i in 1 until points.size) drawLine(if (i <= until) colors[i] else faint, points[i - 1], points[i], 1.6f * down)
    }
}
