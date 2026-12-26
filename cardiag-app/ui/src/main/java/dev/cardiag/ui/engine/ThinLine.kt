package dev.cardiag.ui.engine

import dev.cardiag.coach.Dot
import dev.cardiag.coach.Verdict
import kotlin.math.PI
import kotlin.math.sin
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
 * dot at the right [margin], a flag on it at each moment the user marked, and a coloured dot for everything they did ([dots], D76). Drawn as `trail` in
 * docs/design/balance-and-context-2026-12-26.html, formula by formula, in dp.
 */
@Composable
internal fun ThinLine(state: EngineState, dots: () -> List<Dot>, still: Boolean, colors: PaperColors, margin: Dp, modifier: Modifier = Modifier) {
    val pen = remember(colors, still) { ThinLinePainter(colors, still) }
    Canvas(modifier.preferredFrameRate(FRAMES_PER_SECOND)) {
        state.frame // read here, so that a new frame draws again
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.scale(density, density)
            pen.draw(canvas, size.width / density, size.height / density, margin.value, density, state.car.history, state.timeMs, state.car.flags(), dots())
            canvas.restore()
        }
    }
}

private class ThinLinePainter(private val colors: PaperColors, private val still: Boolean) {
    private val ink = colors.ink.toArgb()
    private val blob = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }

    /** Since when each dot is seen as it is, by its time. */
    private class Seen(val dot: Dot, val sinceMs: Long)
    private val seen = HashMap<Long, Seen>()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeJoin = Paint.Join.ROUND }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; strokeWidth = 2f }
    private val path = Path()
    private val pennant = Path()
    private val window = LineHistory.Window()
    private val rpm = FloatArray(window.tMs.size)
    private var fadedTo = Float.NaN

    fun draw(canvas: Canvas, width: Float, height: Float, margin: Float, density: Float, history: LineHistory, nowMs: Long, flags: List<Flag>, dots: List<Dot>) {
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
        if (dots.isEmpty()) seen.clear() else seen.keys.retainAll { t -> nowMs - t < (SHOWN_S + 1) * 1000 }
        for (i in dots.indices) dot(canvas, dots[i], x(dots[i].tMs), thinLineY(speedAt(dots[i].tMs), height), width, nowMs)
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

    /** One comes with a small jump, and with a ring around it if it is good news; what was done before the line was shown is just there. */
    private fun dot(canvas: Canvas, dot: Dot, x: Float, line: Float, width: Float, nowMs: Long) {
        if (x < -10 || dot.tMs > nowMs) return
        val was = seen[dot.tMs]
        val s = if (was?.dot == dot) was else Seen(dot, if (was == null && nowMs - dot.tMs > LATE_MS) Long.MIN_VALUE / 2 else nowMs).also { seen[dot.tMs] = it }
        val age = (nowMs - s.sinceMs) / 1000f
        val u = age / POPS_S
        val k = if (still || u >= 1) 1f else (u + .55f * sin(u * PI.toFloat())).coerceAtLeast(.01f)
        val y = line + when (dot.verdict) { Verdict.BAD -> APART; Verdict.FINE -> 0f; else -> -APART }
        val shown = (x / (width * .2f)).coerceIn(0f, 1f)
        val color = colors.of(dot.verdict).toArgb()
        blob.color = color
        blob.alpha = (255 * shown).toInt()
        canvas.drawCircle(x, y, k * if (dot.verdict == Verdict.BEST) 6f else 5f, blob)
        if (!dot.news || still || age >= RINGS_S) return
        ring.color = color
        ring.alpha = (255 * shown * (1 - age / RINGS_S)).toInt()
        canvas.drawCircle(x, y, 6 + age * 16, ring)
    }

    /** The line's own height at [tMs], for the foot of a flag; 0 where nothing is known. */
    private fun speedAt(tMs: Long): Float {
        for (i in 0 until window.count) if (window.tMs[i] >= tMs) return rpm[i]
        return if (window.count == 0) 0f else rpm[window.count - 1]
    }

    private companion object {
        const val DOT = 4.5f
        /** How far from the line good and bad stand. */
        const val APART = 13f
        const val LATE_MS = 6_000L
        const val POPS_S = .32f
        const val RINGS_S = .9f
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

/** Where an engine speed stands in a line [height] dp high: [risen] from its foot to its top, with room for the dots on both sides. Squeezed, it keeps less around it. */
internal fun thinLineY(rpm: Float, height: Float): Float {
    val edge = minOf(10f, height / 5)
    return height - 2 * edge - risen(rpm) * (height - 3.8f * edge)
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
