package dev.cardiag.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.cardiag.live.AskedStrip
import dev.cardiag.live.RecorderStrip
import dev.cardiag.ui.engine.PaperFeed
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Scan screen's paper (D49): the car's own messages above, what the phone asks and the car answers below, time
 * running right to left into the pen on the right margin. Drawn as website/page.html's `scanDraw`, formula by formula,
 * in dp (1 page px = 1 dp). Every frame reads the two strips once; nothing is recomposed for a frame.
 */
@Composable
internal fun ScanPaper(broadcast: RecorderStrip, asked: AskedStrip, connected: () -> Boolean, reason: () -> String?, range: PaperRange) {
    val context = LocalContext.current
    val fontScale = LocalDensity.current.fontScale
    val painter = remember(range, fontScale) {
        fun face(id: Int) = checkNotNull(ResourcesCompat.getFont(context, id))
        ScanPainter(range.awake, face(R.font.barlow_medium), face(R.font.barlow_condensed_medium), face(R.font.barlow_condensed_semibold), fontScale.coerceIn(1f, 1.25f))
    }
    var nowMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // the moment of a frame, on the clock the questions and messages are timed by
            val offset = SystemClock.elapsedRealtimeNanos() - System.nanoTime()
            while (true) withFrameNanos { nowMs = (it + offset) / 1_000_000 }
        }
    }
    Canvas(Modifier.fillMaxWidth().height(ScanPainter.HEIGHT.dp).semantics { contentDescription = "The recorder: what the car says by itself, and what is asked and answered" }) {
        val t = nowMs // read only here: a new frame draws again, and recomposes nothing
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.scale(density, density)
            painter.draw(canvas, size.width / density, density, t, broadcast, asked, connected(), reason())
            canvas.restore()
        }
    }
}

/** Paints, arrays and texts are made once and reused from frame to frame. */
internal class ScanPainter(colors: PaperColors, medium: Typeface, condensed: Typeface, condensedBold: Typeface, textScale: Float) {
    private val ink = colors.ink.toArgb()
    private val soft = colors.soft.toArgb()
    private val rule = colors.rule.toArgb()
    private val red = colors.red.toArgb()
    private val paper = colors.paper.toArgb()

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** For the ticks: exactly upright, so smoothing their edges would cost time and show nothing. */
    private val upright = Paint().apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val section = text(medium, 13f * textScale, soft)
    private val broadcastId = text(condensed, 12f * textScale, soft)
    private val moduleId = text(condensedBold, 16f * textScale, ink)
    private val moduleLine = text(medium, 12f * textScale, soft)
    private val reasonText = text(medium, 15f * textScale, soft).apply { textAlign = Paint.Align.CENTER }

    private fun text(face: Typeface, size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        textSize = size
        this.color = color
    }

    private val ticks = RecorderStrip.Ticks()
    private val askedTicks = AskedStrip.Ticks()
    private var thin = FloatArray(RecorderStrip.MOST_ROWS * RecorderStrip.KEPT * 4)
    private var thick = FloatArray(thin.size)
    /** Every id's name, made the first time it is drawn. */
    private val names = arrayOfNulls<String>(0x800)
    private val keyWords = arrayOf("answered", "refused", "no reply")
    private val keyKinds = intArrayOf(AskedStrip.ANSWERED, AskedStrip.REFUSED, AskedStrip.NO_REPLY)
    /** The key's words are measured once. */
    private val keyWidths = FloatArray(keyWords.size) { section.measureText(keyWords[it]) }

    private var pen = 0f
    private var nowMs = 0L
    private var pixelsPerDp = 1f

    /** [width] in dp; [pixelsPerDp] so the paper moves by whole pixels ([PaperFeed]). */
    fun draw(canvas: Canvas, width: Float, pixelsPerDp: Float, nowMs: Long, broadcast: RecorderStrip, asked: AskedStrip, connected: Boolean, reason: String?) {
        this.nowMs = nowMs
        this.pixelsPerDp = pixelsPerDp
        pen = width - MARGIN
        val fromMs = nowMs - ((pen - X0) / PaperFeed.UNITS_PER_SECOND * 1000).toLong() - AskedStrip.BUCKET_MS
        grid(canvas)
        canvas.drawText("Broadcast", MARGIN, 14f, section)
        canvas.drawText("Asked", MARGIN, 262f, section)
        broadcastRows(canvas, broadcast, fromMs, connected)
        askedRows(canvas, asked, fromMs, reason)
        legend(canvas)
    }

    private fun x(tMs: Long) = PaperFeed.x(tMs, nowMs, pixelsPerDp, pen)

    private fun Canvas.line(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int) {
        stroke.strokeWidth = width
        stroke.color = color
        drawLine(x0, y0, x1, y1, stroke)
    }

    /** A rule line every second of paper, from the first broadcast row to the foot. */
    private fun grid(canvas: Canvas) {
        var t = nowMs - nowMs % 1000
        while (true) {
            val x = x(t)
            if (x < X0) break
            canvas.line(x, TOP, x, FOOT, .8f, rule)
            t -= 1000
        }
    }

    /** The car's own messages, as on the recorder D41 took off: a tick for six messages, grey and quieter than the asking. */
    private fun broadcastRows(canvas: Canvas, strip: RecorderStrip, fromMs: Long, connected: Boolean) {
        val ids = strip.ids // once, because it may change meanwhile
        var nThin = 0
        var nThick = 0
        for (row in ids.indices) {
            val id = ids[row]
            val y = TOP + (row + 1) * PITCH - 1
            canvas.line(X0, y, pen, y, .6f, rule)
            broadcastId.alpha = if (connected && strip.heard(id, nowMs)) 255 else 90
            val name = names[id] ?: "%03X".format(id).also { names[id] = it }
            canvas.drawText(name, MARGIN, y, broadcastId)
            strip.read(id, fromMs, ticks, untilMs = nowMs)
            val rare = strip.rare(id, nowMs)
            if (rare && nThick + ticks.count * 4 > thick.size) thick = thick.copyOf(nThick + ticks.count * 4)
            if (!rare && nThin + ticks.count * 4 > thin.size) thin = thin.copyOf(nThin + ticks.count * 4)
            for (i in 0 until ticks.count) {
                val x = x(ticks.tMs[i])
                if (x < X0) continue
                val top = y - ticks.height[i] * (PITCH - 3)
                if (rare) {
                    thick[nThick++] = x; thick[nThick++] = y; thick[nThick++] = x; thick[nThick++] = top
                } else {
                    thin[nThin++] = x; thin[nThin++] = y; thin[nThin++] = x; thin[nThin++] = top
                }
            }
        }
        upright.color = soft
        upright.alpha = (.75f * 255).roundToInt()
        upright.strokeWidth = 1f
        canvas.drawLines(thin, 0, nThin, upright)
        upright.strokeWidth = 2f
        canvas.drawLines(thick, 0, nThick, upright)
    }

    /** What is asked, a row for each module; a tick for each 60 ms of paper; the pen, red only while the phone asks. */
    private fun askedRows(canvas: Canvas, strip: AskedStrip, fromMs: Long, reason: String?) {
        val rows = strip.rows
        val asking = strip.asking
        val pitch = min(102f, ASKED_HEIGHT / maxOf(rows.size, 2))
        val tall = pitch - 26
        fun baseline(i: Int) = ASKED_TOP + (i + 1) * pitch - 6
        for (i in rows.indices) {
            val row = rows[i]
            val y = baseline(i)
            canvas.drawText(row.label, MARGIN, y - pitch + 30, moduleId)
            fitted(canvas, row.line, y - pitch + 45)
            canvas.line(X0, y, pen, y, .8f, rule)
            strip.read(row.key, fromMs, askedTicks, untilMs = nowMs)
            for (k in 0 until askedTicks.count) {
                val x = x(askedTicks.tMs[k])
                if (x < X0) continue
                when (askedTicks.kind[k]) {
                    AskedStrip.ANSWERED -> canvas.line(x, y, x, y - tall * height(askedTicks.bytes[k]), 1.6f, ink)
                    AskedStrip.REFUSED -> canvas.line(x, y, x, y - 7, 1f, ink)
                    else -> canvas.line(x, y, x, y - 7, 1f, faint(soft, .6f))
                }
            }
        }
        if (rows.isEmpty() && reason != null) {
            val middle = (X0 + pen) / 2
            val w = reasonText.measureText(reason) + 16
            fill.color = paper
            canvas.drawRect(middle - w / 2, 322f, middle + w / 2, 348f, fill)
            canvas.drawText(reason, middle, 340f, reasonText)
        }
        var at = -1
        for (i in rows.indices) if (rows[i].key == asking) at = i
        if (asking != null) {
            canvas.line(pen, 4f, pen, FOOT, 1.5f, red)
            if (at >= 0) {
                fill.color = red
                canvas.drawCircle(pen, baseline(at) - 4, 4.5f, fill)
            }
        } else {
            canvas.line(pen, 4f, pen, FOOT, 1f, soft)
        }
    }

    /** The line under a module's id, squeezed to fit the id column, as the page's fillText with a width does. */
    private fun fitted(canvas: Canvas, text: String, y: Float) {
        val room = X0 - 28
        val w = moduleLine.measureText(text)
        if (w <= room) return canvas.drawText(text, MARGIN, y, moduleLine)
        canvas.save()
        canvas.scale(room / w, 1f, MARGIN, y)
        canvas.drawText(text, MARGIN, y, moduleLine)
        canvas.restore()
    }

    private fun legend(canvas: Canvas) {
        var x = X0
        val y = HEIGHT - 8f
        for (k in keyWords.indices) {
            when (keyKinds[k]) {
                AskedStrip.ANSWERED -> canvas.line(x, y, x, y - 16, 1.6f, ink)
                AskedStrip.REFUSED -> canvas.line(x, y, x, y - 7, 1f, ink)
                else -> canvas.line(x, y, x, y - 7, 1f, faint(soft, .6f))
            }
            canvas.drawText(keyWords[k], x + 7, y, section)
            x += keyWidths[k] + 26
        }
    }

    private fun faint(color: Int, alpha: Float) = (color and 0xFFFFFF) or ((alpha * 255).roundToInt() shl 24)

    companion object {
        /** The drawing's height in dp, and its parts (D49; the page's `scanDraw`). */
        const val HEIGHT = 520
        private const val MARGIN = 22f
        private const val X0 = 78f
        private const val TOP = 24f
        private const val FOOT = HEIGHT - 30f
        private const val PITCH = 12.5f
        private const val ASKED_TOP = 276f
        private const val ASKED_HEIGHT = 204f

        /** An answered tick: a one-byte reply stands at 45 %, 64 bytes or more at full height. */
        internal fun height(bytes: Int) = .45f + .55f * min(1f, (bytes - 1).coerceAtLeast(0) / 63f)
    }
}
