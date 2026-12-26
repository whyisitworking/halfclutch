package dev.cardiag.ui.engine

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.unit.Dp
import dev.cardiag.live.Flag
import dev.cardiag.live.LineHistory
import dev.cardiag.ui.PaperColors

/**
 * The last minute of the live car's engine speed (D64, D71): a thin line in ink, with no number and no label, running to a
 * dot at the right [margin], and a flag on it at each moment the user marked. Drawn as `trail` in
 * docs/design/balance-and-context-2026-12-26.html, formula by formula, in dp.
 */
@Composable
internal fun ThinLine(state: EngineState, colors: PaperColors, margin: Dp, modifier: Modifier = Modifier) {
    val pen = remember(colors) { ThinLinePainter(colors.ink.toArgb()) }
    Canvas(modifier.preferredFrameRate(FRAMES_PER_SECOND)) {
        state.frame // read here, so that a new frame draws again
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.scale(density, density)
            pen.draw(canvas, size.width / density, size.height / density, margin.value, density, state.car.history, state.timeMs, state.car.flags())
            canvas.restore()
        }
    }
}

private class ThinLinePainter(private val ink: Int) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeJoin = Paint.Join.ROUND }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; strokeWidth = 2f }
    private val path = Path()
    private val pennant = Path()
    private val window = LineHistory.Window()
    private val rpm = FloatArray(window.tMs.size)
    private var fadedTo = Float.NaN

    fun draw(canvas: Canvas, width: Float, height: Float, margin: Float, density: Float, history: LineHistory, nowMs: Long, flags: List<Flag>) {
        val pen = width - margin
        val perSecond = pen / SHOWN_S
        fun x(tMs: Long) = PaperFeed.x(tMs, nowMs, density, pen, perSecond)
        if (width != fadedTo) {
            fadedTo = width
            // out of nothing at the left edge
            line.shader = LinearGradient(0f, 0f, width * .25f, 0f, ink and 0xFFFFFF, ink, Shader.TileMode.CLAMP)
        }
        history.read(nowMs - SHOWN_S * 1000 - LEAD_IN_MS, window, untilMs = nowMs)
        settle(window, rpm)
        // with no news for a while the line stops where it was, instead of pretending nothing changed
        val stale = window.stale(nowMs)
        path.rewind()
        for (i in 0 until window.count) {
            val starts = i == 0 || window.gapAfter(i - 1)
            // one point in each tenth of a second is all that can be seen, and the same ones as the line moves
            if (!starts && i < window.count - 1 && !window.gapAfter(i) && window.tMs[i] / STEP_MS == window.tMs[i - 1] / STEP_MS) continue
            val y = thinLineY(rpm[i], height)
            if (starts) path.moveTo(x(window.tMs[i]), y) else path.lineTo(x(window.tMs[i]), y)
        }
        val now = if (stale) thinLineY(0f, height) else thinLineY(rpm[window.count - 1], height)
        if (!stale) path.lineTo(pen, now)
        canvas.drawPath(path, line)
        canvas.drawCircle(pen, now, DOT, solid)
        for (i in flags.indices) {
            val flag = flags[i]
            if (flag.tMs > nowMs) continue
            val at = x(flag.tMs)
            if (at < -PENNANT) continue
            val foot = thinLineY(speedAt(flag.tMs), height)
            val top = maxOf(3f, foot - POLE)
            canvas.drawLine(at, foot, at, top, solid)
            pennant.rewind()
            pennant.moveTo(at, top); pennant.lineTo(at + PENNANT, top + 5); pennant.lineTo(at, top + 10); pennant.close()
            canvas.drawPath(pennant, solid)
        }
    }

    /** The line's own height at [tMs], for the foot of a flag; 0 where nothing is known. */
    private fun speedAt(tMs: Long): Float {
        for (i in 0 until window.count) if (window.tMs[i] >= tMs) return rpm[i]
        return if (window.count == 0) 0f else rpm[window.count - 1]
    }

    private companion object {
        const val DOT = 4.5f
        const val POLE = 32f
        const val PENNANT = 12f
        /** Starts a little before the edge, so that the settling is done where the line can be seen. */
        const val LEAD_IN_MS = 1_500L
    }
}

/** What the line shows, in s. */
private const val SHOWN_S = 60L
private const val STEP_MS = 100L

/** Smooths the engine speed as a slow pen would, into [rpm]; after a gap it starts anew. */
internal fun settle(window: LineHistory.Window, rpm: FloatArray) {
    for (i in 0 until window.count) {
        rpm[i] = if (i == 0 || window.gapAfter(i - 1)) window.rpm[i]
        else rpm[i - 1] + (window.rpm[i] - rpm[i - 1]) * minOf(1f, (window.tMs[i] - window.tMs[i - 1]) / 1000f * SETTLES_PER_SECOND)
    }
}

private const val SETTLES_PER_SECOND = 4f

/** Where an engine speed stands in a line [height] dp high: [risen] from its foot to its top. Squeezed, it keeps less around it. */
internal fun thinLineY(rpm: Float, height: Float): Float {
    val edge = minOf(10f, height / 5)
    return height - edge - risen(rpm) * (height - 3 * edge)
}

/** How high an engine speed stands in any line, live or past (D71): 600 at its foot, 3,000 at its top, and never outside. */
internal fun risen(rpm: Float) = ((rpm - 600) / 2400).coerceIn(0f, 1f)

/** A whole drive's line without its spikes: each point the average of the 2 % of the drive around it. */
internal fun evened(rpm: FloatArray): FloatArray {
    val reach = rpm.size / 100
    return FloatArray(rpm.size) { i ->
        val from = maxOf(i - reach, 0)
        val to = minOf(i + reach, rpm.lastIndex)
        var sum = 0f
        for (k in from..to) sum += rpm[k]
        sum / (to - from + 1)
    }
}
