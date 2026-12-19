package dev.cardiag.ui.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import dev.cardiag.live.Flag
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.ui.PaperColors
import dev.cardiag.live.RecorderStrip
import dev.cardiag.ui.engine.EngineMotion.CRANK_Y
import dev.cardiag.ui.engine.EngineMotion.HEAD
import dev.cardiag.ui.engine.GasDots.Companion.CYLINDER_X
import dev.cardiag.ui.engine.GasDots.Companion.EGR_X
import dev.cardiag.ui.engine.GasDots.Companion.EXHAUST_Y
import dev.cardiag.ui.engine.GasDots.Companion.INTAKE_Y
import dev.cardiag.ui.engine.PaperFeed.PEN_X
import dev.cardiag.ui.engine.PaperFeed.UNITS_PER_SECOND
import dev.cardiag.ui.mix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws the approved live screen's two pages (docs/design/approved) on a plain Android canvas, so the
 * same code can move to a SurfaceView if Compose ever proves too slow. Everything is in drawing
 * units, 390 x 500. Nothing is allocated while drawing, and dots and ticks go out in batches.
 */
class EnginePainter(
    private val colors: PaperColors,
    medium: Typeface,
    semibold: Typeface,
    condensed: Typeface,
    textScale: Float,
) {
    private val ink = colors.ink.toArgb()
    private val red = colors.red.toArgb()
    private val rule = colors.rule.toArgb()
    private val soft = colors.soft.toArgb()
    private val metal = colors.metal.toArgb()
    private val paperColor = colors.paper.toArgb()
    private val air = colors.air.toArgb()


    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val paperFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paperColor }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    /** For the ticks: exactly upright, so smoothing their edges would cost time and show nothing. */
    private val upright = Paint().apply { isAntiAlias = false; style = Paint.Style.STROKE; color = ink }
    private val paperStroke = Paint(stroke).apply { color = paperColor }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = 2.9f }
    private val label = text(medium, 13f * textScale)
    private val lineLabel = text(medium, 15f * textScale)
    private val loadLabel = text(semibold, 15f * textScale).apply { textAlign = Paint.Align.RIGHT }
    private val flagText = text(semibold, 14f * textScale)
    private val idText = text(condensed, 14f * min(textScale, 1.15f))

    private fun text(face: Typeface, size: Float) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        textSize = size
        color = ink
        fontFeatureSettings = "tnum"
    }

    private val exhaustPipe = Path()
    private val intakePipe = Path()
    private val rod = Path()
    private val valve = Path()
    private val shape = Path()
    private val hatching: FloatArray
    private val points = FloatArray(GAS * 2)

    /** The walls and their hatching never move, so they are drawn once and reused as a picture. */
    private var walls: Bitmap? = null
    /** Pixels per drawing unit, from [prepare]. */
    private var scale = 1f
    private var wallsScale = 0f
    private val wallsAt = RectF(0f, WALLS_TOP, WIDTH, WALLS_BOTTOM)
    private val window = LineHistory.Window()
    private val ticks = RecorderStrip.Ticks()
    /** Room for every tick of every row, so a busy car can never push the lower rows off the paper. */
    private var thin = FloatArray(0)
    private var thick = FloatArray(0)
    private val gasX = Array(4) { FloatArray(GAS) }
    private val gasY = Array(4) { FloatArray(GAS) }
    private var left = Float.NaN
    private var egrPercent = -1
    private var egrLabel = ""
    private var loadPercent = -1
    private var loadText = ""

    init {
        val random = Random(3)
        for (c in 0..3) for (i in 0 until GAS) { gasX[c][i] = random.nextFloat() * 2 - 1; gasY[c][i] = random.nextFloat() }
        hatching = hatch()
    }

    private fun hatch(): FloatArray {
        val lines = ArrayList<Float>()
        val bottom = HEAD + WALL
        for (x in CYLINDER_X) for (x0 in floatArrayOf(x - BORE - WALL_WIDTH, x + BORE)) {
            var y = HEAD - 10
            while (y < bottom + 6) {
                // from (x0, y + 7) up to (x0 + 7, y), cut to the wall
                val from = ((y + 7 - bottom) / 7).coerceIn(0f, 1f)
                val to = ((y + 7 - HEAD) / 7).coerceIn(0f, 1f)
                if (to > from) lines += listOf(x0 + from * 7, y + 7 - from * 7, x0 + to * 7, y + 7 - to * 7)
                y += 5
            }
        }
        return lines.toFloatArray()
    }

    private fun buildPipes(leftEdge: Float) {
        if (leftEdge == left) return
        left = leftEdge
        exhaustPipe.rewind()
        exhaustPipe.moveTo(leftEdge - 4, EXHAUST_Y); exhaustPipe.lineTo(EGR_X, EXHAUST_Y); exhaustPipe.lineTo(EGR_X, INTAKE_Y)
        intakePipe.rewind()
        intakePipe.moveTo(leftEdge - 4, INTAKE_Y); intakePipe.lineTo(EGR_X, INTAKE_Y); intakePipe.lineTo(EGR_X, EXHAUST_Y + 20)
        for (x in CYLINDER_X) {
            exhaustPipe.moveTo(x + 14, EXHAUST_Y); exhaustPipe.lineTo(x + 14, HEAD)
            intakePipe.moveTo(x - 14, INTAKE_Y); intakePipe.lineTo(x - 14, HEAD)
        }
    }

    /** Call before drawing, with the pixels per drawing unit. */
    fun prepare(pixelsPerUnit: Float) {
        scale = pixelsPerUnit
    }

    private fun drawWalls() {
        if (scale == wallsScale || scale <= 0) return
        wallsScale = scale
        val w = ceil(WIDTH * scale).toInt()
        val h = ceil((WALLS_BOTTOM - WALLS_TOP) * scale).toInt()
        walls = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { picture ->
            val canvas = Canvas(picture)
            canvas.scale(w / WIDTH, h / (WALLS_BOTTOM - WALLS_TOP))
            canvas.translate(0f, -WALLS_TOP)
            stroke.strokeWidth = .7f
            stroke.color = soft
            canvas.drawLines(hatching, stroke)
            stroke.strokeWidth = 1.3f
            stroke.color = ink
            for (x in CYLINDER_X) for (x0 in floatArrayOf(x - BORE - WALL_WIDTH, x + BORE)) canvas.drawRect(x0, HEAD, x0 + WALL_WIDTH, HEAD + WALL, stroke)
        }
    }

    private fun Canvas.line(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int) {
        stroke.strokeWidth = width
        stroke.color = color
        drawLine(x0, y0, x1, y1, stroke)
    }

    private fun Canvas.box(x: Float, y: Float, w: Float, h: Float) {
        fill.color = metal
        drawRect(x, y, x + w, y + h, fill)
        stroke.strokeWidth = 1.3f
        stroke.color = ink
        drawRect(x, y, x + w, y + h, stroke)
    }

    private fun Canvas.dots(set: DotSet, color: Int) {
        dot.color = color
        drawPoints(set.xy, 0, set.count * 2, dot)
    }

    /** [leftEdge] is where the screen's left edge falls in drawing units, so the pipes run off it. */
    fun engine(canvas: Canvas, s: LiveSnapshot, crank: Double, dots: GasDots, leftEdge: Float) {
        buildPipes(leftEdge)
        drawWalls()
        val on = (s.engineRpm ?: 0f) >= GasDots.RUNNING
        val load = s.load ?: UNKNOWN_LOAD
        val hot = EngineMotion.heat(load)

        // exhaust pipe behind, intake pipe in front; the exhaust pipe warms with load
        stroke.strokeWidth = 17f
        stroke.color = ink
        canvas.drawPath(exhaustPipe, stroke)
        val warm = mix(colors.paper, colors.red, hot * .42f).toArgb()
        if (hot > 0) {
            stroke.strokeWidth = 14.4f
            stroke.color = warm
            canvas.drawPath(exhaustPipe, stroke)
        } else {
            paperStroke.strokeWidth = 14.4f
            canvas.drawPath(exhaustPipe, paperStroke)
        }
        if (on) { canvas.dots(dots.exhaust, ink); canvas.dots(dots.egrBehind, red) }
        stroke.strokeWidth = 17f
        stroke.color = ink
        canvas.drawPath(intakePipe, stroke)
        paperStroke.strokeWidth = 14.4f
        canvas.drawPath(intakePipe, paperStroke)
        canvas.drawRect(EGR_X - 7.2f, EXHAUST_Y + 4, EGR_X + 7.2f, INTAKE_Y, paperFill)
        if (hot > 0) {
            fill.color = warm
            canvas.drawRect(EGR_X - 7.2f, EXHAUST_Y + 4, EGR_X + 7.2f, EXHAUST_Y + 24, fill)
        }
        canvas.line(EGR_X - 7.9f, EXHAUST_Y + 8, EGR_X - 7.9f, INTAKE_Y - 8, 1.3f, ink)
        canvas.line(EGR_X + 7.9f, EXHAUST_Y, EGR_X + 7.9f, INTAKE_Y, 1.3f, ink)
        if (on) { canvas.dots(dots.air, air); canvas.dots(dots.egrFront, red) }

        // the EGR valve's plate: flat when closed, upright when open
        val turn = ((s.egr ?: 0f) / .5f).coerceIn(0f, 1f) * PI.toFloat() / 2
        canvas.line(EGR_X - 7 * cos(turn), EGR_Y - 7 * sin(turn), EGR_X + 7 * cos(turn), EGR_Y + 7 * sin(turn), 3f, red)
        fill.color = ink
        canvas.drawCircle(EGR_X, EGR_Y, 2f, fill)

        canvas.box(16f, CRANK_Y - 6, 27f, 12f)
        for (c in 0..2) canvas.box(CYLINDER_X[c] + 23, CRANK_Y - 6, 30f, 12f)
        canvas.box(CYLINDER_X[3] + 23, CRANK_Y - 6, 26f, 12f)
        canvas.box(CYLINDER_X[3] + 49, CRANK_Y - 20, 9f, 40f)
        walls?.let { canvas.drawBitmap(it, null, wallsAt, null) }
        for (c in 0..3) cylinder(canvas, c, EngineMotion.firing(crank, c), on, load, hot)

        if (!on) return
        canvas.drawText("Exhaust out", 18f, 15f, label)
        canvas.drawText("Air in", 18f, INTAKE_Y - 14, label)
        val egr = s.egr ?: return
        val percent = (egr * 100).roundToInt()
        if (percent != egrPercent) { egrPercent = percent; egrLabel = "EGR $percent % open" }
        label.textAlign = Paint.Align.RIGHT
        canvas.drawText(egrLabel, 372f, 15f, label)
        label.textAlign = Paint.Align.LEFT
    }

    private fun cylinder(canvas: Canvas, c: Int, f: Float, on: Boolean, load: Float, hot: Float) {
        val x = CYLINDER_X[c]
        val pinY = EngineMotion.crankPinY(f)
        val wristY = EngineMotion.pistonPinY(f)
        val crown = EngineMotion.crownY(f)
        // the same dots are squeezed by the piston, so compression can be seen
        val burn = if (on && f < .25f) exp(-f * (12 - 6 * hot)) * (.3f + .7f * load) else 0f
        if (burn > .004f) {
            fill.color = (red and 0xFFFFFF) or ((burn * 255).roundToInt().coerceAtMost(255) shl 24)
            canvas.drawRect(x - BORE, HEAD, x + BORE, crown, fill)
        }
        if (on) {
            val filled = if (f in .5f..<.75f) (f - .5f) * 4 else 1f
            val gone = if (f > .25f && f < .5f) (f - .25f) * 4 else 0f
            var n = 0
            for (i in 0 until GAS) {
                val share = i / GAS.toFloat()
                if (share > filled || share < gone) continue
                points[n++] = x + gasX[c][i] * (BORE - 4)
                points[n++] = HEAD + 2 + gasY[c][i] * (crown - HEAD - 4)
            }
            dot.color = when {
                f < .25f -> if (burn > .4f) paperColor else red
                f < .5f -> ink
                else -> air
            }
            canvas.drawPoints(points, 0, n, dot)
        }

        rod.rewind()
        rod.moveTo(x - 4, wristY); rod.lineTo(x - 6, pinY); rod.lineTo(x + 6, pinY); rod.lineTo(x + 4, wristY); rod.close()
        canvas.drawPath(rod, paperFill)
        stroke.strokeWidth = 1.3f
        stroke.color = ink
        canvas.drawPath(rod, stroke)
        val cs = EngineMotion.crankCos(f)
        val sn = abs(EngineMotion.crankSin(f))
        val webA = pinY - 8 * (if (cs == 0f) 1f else sign(cs)) * abs(cs) - 4 * sn
        val webB = CRANK_Y + 32 * cs + 6 * sn
        val webTop = min(min(webA, webB), CRANK_Y - 8)
        val webHeight = max(abs(webA - webB), 16f)
        canvas.box(x - 23, webTop, 8f, webHeight)
        canvas.box(x + 15, webTop, 8f, webHeight)
        canvas.box(x - 15, pinY - 6, 30f, 12f)

        val pl = x - BORE + 1.2f
        val pr = x + BORE - 1.2f
        fill.color = ink
        canvas.drawRoundRect(pl, crown, pr, crown + 35, 2f, 2f, fill)
        if (hot > 0) {
            fill.color = colors.heat(hot).toArgb()
            canvas.drawRect(pl, crown, pr, crown + 5, fill)
        }
        fill.color = paperColor
        canvas.drawRect(pl, crown + 5, pr, crown + 6.3f, fill)
        canvas.drawRect(pl, crown + 9.5f, pr, crown + 10.8f, fill)
        canvas.drawRect(pl, crown + 14, pr, crown + 15.3f, fill)
        canvas.drawCircle(x, wristY + 6, 4.6f, fill)

        canvas.line(x - BORE - WALL_WIDTH, HEAD, x - 22, HEAD, 1.6f, ink)
        canvas.line(x - 6, HEAD, x + 6, HEAD, 1.6f, ink)
        canvas.line(x + 22, HEAD, x + BORE + WALL_WIDTH, HEAD, 1.6f, ink)
        valve(canvas, x - 14, if (on) EngineMotion.lift(f, EngineMotion.INTAKE_OPENS) else 0f)
        valve(canvas, x + 14, if (on) EngineMotion.lift(f, EngineMotion.EXHAUST_OPENS) else 0f)
        fill.color = if (burn > .15f) red else ink
        canvas.drawRect(x - 1.6f, HEAD - 17, x + 1.6f, HEAD + 3, fill)
    }

    private fun valve(canvas: Canvas, x: Float, lift: Float) {
        val y = HEAD + lift * EngineMotion.VALVE_TRAVEL
        canvas.line(x, y - 20, x, y, 1.5f, ink)
        valve.rewind()
        valve.moveTo(x - 8, y + 2); valve.lineTo(x + 8, y + 2); valve.lineTo(x + 2, y - 3); valve.lineTo(x - 2, y - 3); valve.close()
        fill.color = ink
        canvas.drawPath(valve, fill)
    }

    /** Engine speed under the engine: height is speed, redness and thickness are load. */
    fun speedLine(canvas: Canvas, s: LiveSnapshot, history: LineHistory, nowMs: Long, flags: List<Flag>) {
        canvas.line(18f, 495f, 370f, 495f, 1f, rule)
        val y = trace(canvas, history, nowMs, 18f, 382f, 495f, wash = true)
        flags(canvas, flags, nowMs, 18f, 376f, 474f)
        nib(canvas, y, 376f)
        canvas.drawText("Engine speed", 18f, 364f, lineLabel)
        val load = s.load ?: return
        val percent = (load * 100).roundToInt()
        if (percent != loadPercent) { loadPercent = percent; loadText = "Load $percent %" }
        canvas.drawText(loadText, 372f, 364f, loadLabel)
    }

    /** The recorder page: the engine line above one row for each message type. */
    fun recorder(canvas: Canvas, strip: RecorderStrip, history: LineHistory, nowMs: Long, flags: List<Flag>) {
        val x0 = 56f
        var t = nowMs - nowMs % 1000
        while (t > 0) {
            val x = x(t, nowMs)
            if (x < x0) break
            canvas.line(x, 4f, x, 500f, .8f, rule)
            t -= 1000
        }
        val rowHeight = (500f - ROWS_TOP - 5) / strip.ids.size
        val from = nowMs - ((PEN_X - x0) / UNITS_PER_SECOND * 1000).toLong()
        val room = strip.ids.size * RecorderStrip.KEPT * 4
        if (thin.size < room) { thin = FloatArray(room); thick = FloatArray(strip.ids.size * RARE * 4) }
        var nThin = 0
        var nThick = 0
        for (row in strip.ids.indices) {
            val y = ROWS_TOP + (row + 1) * rowHeight - 1
            canvas.line(x0, y, PEN_X, y, .7f, rule)
            strip.read(row, from, ticks)
            idText.alpha = if (ticks.count > 0) 255 else 90
            canvas.drawText(names(strip)[row], 18f, y, idText)
            // rare messages get a heavier tick, so a single one can be seen
            val rare = ticks.count in 1..RARE
            for (i in 0 until ticks.count) {
                val x = x(ticks.tMs[i], nowMs)
                val top = y - ticks.height[i] * (rowHeight - 4)
                if (rare) {
                    thick[nThick++] = x; thick[nThick++] = y; thick[nThick++] = x; thick[nThick++] = top
                } else {
                    thin[nThin++] = x; thin[nThin++] = y; thin[nThin++] = x; thin[nThin++] = top
                }
            }
        }
        upright.strokeWidth = 1f
        canvas.drawLines(thin, 0, nThin, upright)
        upright.strokeWidth = 2f
        canvas.drawLines(thick, 0, nThick, upright)
        val y = trace(canvas, history, nowMs, x0, 30f, 86f, wash = false)
        flags(canvas, flags, nowMs, x0, 4f, 4f)
        nib(canvas, y, 4f)
    }

    private var namesFor: List<Int>? = null
    private var idNames: List<String> = emptyList()
    private fun names(strip: RecorderStrip): List<String> {
        if (namesFor !== strip.ids) { namesFor = strip.ids; idNames = strip.ids.map { "%03X".format(it) } }
        return idNames
    }

    private fun x(tMs: Long, nowMs: Long) = PaperFeed.x(tMs, nowMs, scale)

    private fun level(load: Float) = if (load.isNaN()) 0 else (EngineMotion.heat(load) * LEVELS).roundToInt()

    /** Returns the height of the newest point. Stretches of equal load are drawn as one path each. */
    private fun trace(canvas: Canvas, history: LineHistory, nowMs: Long, x0: Float, top: Float, bottom: Float, wash: Boolean): Float {
        history.read(nowMs - ((PEN_X - x0) / UNITS_PER_SECOND * 1000).toLong(), window)
        if (window.count == 0) return bottom
        fun y(rpm: Float) = bottom - (rpm / FULL_RPM).coerceIn(0f, 1.05f) * (bottom - top)
        // with no news for a while the line stops where it was, instead of pretending nothing changed
        val stale = window.stale(nowMs)
        canvas.save()
        canvas.clipRect(x0, top - 12, PEN_X, bottom + 3)
        var start = 0
        while (start < window.count) {
            val level = level(window.load[start])
            var end = start
            while (end + 1 < window.count && level(window.load[end + 1]) == level) end++
            val last = min(end + 1, window.count - 1) // joins on to the next stretch
            val endX = if (last == window.count - 1 && !stale) PEN_X else x(window.tMs[last], nowMs)
            if (wash && level > 0) {
                shape.rewind()
                shape.moveTo(x(window.tMs[start], nowMs), bottom)
                for (i in start..last) shape.lineTo(x(window.tMs[i], nowMs), y(window.rpm[i]))
                shape.lineTo(endX, y(window.rpm[last]))
                shape.lineTo(endX, bottom)
                shape.close()
                fill.color = (red and 0xFFFFFF) or ((level * 51 / LEVELS) shl 24)
                canvas.drawPath(shape, fill)
            }
            shape.rewind()
            shape.moveTo(x(window.tMs[start], nowMs), y(window.rpm[start]))
            for (i in start + 1..last) shape.lineTo(x(window.tMs[i], nowMs), y(window.rpm[i]))
            shape.lineTo(endX, y(window.rpm[last]))
            stroke.color = colors.heat(level / LEVELS.toFloat()).toArgb()
            stroke.strokeWidth = 2.2f + 2.8f * level / LEVELS
            canvas.drawPath(shape, stroke)
            start = end + 1
        }
        canvas.restore()
        return if (stale) bottom else y(window.rpm[window.count - 1])
    }

    private fun flags(canvas: Canvas, flags: List<Flag>, nowMs: Long, x0: Float, top: Float, labelTop: Float) {
        for (i in flags.indices) {
            val flag = flags[i]
            val x = x(flag.tMs, nowMs)
            if (x < x0 || flag.tMs > nowMs) continue
            canvas.line(x, top, x, 500f, if (flag.byYou) 2.4f else 1.2f, ink)
            val w = flagText.measureText(flag.label) + 12
            if (x - x0 < w) continue
            val h = flagText.textSize * 1.5f
            if (flag.byYou) {
                fill.color = ink
                canvas.drawRect(x - w, labelTop, x, labelTop + h, fill)
                flagText.color = paperColor
            } else {
                canvas.drawRect(x - w, labelTop, x, labelTop + h, paperFill)
                stroke.strokeWidth = 1.2f
                canvas.drawRect(x - w, labelTop, x, labelTop + h, stroke)
                flagText.color = ink
            }
            canvas.drawText(flag.label, x - w + 6, labelTop + h * .74f, flagText)
        }
    }

    private fun nib(canvas: Canvas, y: Float, top: Float) {
        canvas.line(PEN_X, top, PEN_X, 500f, 1.5f, red)
        shape.rewind()
        shape.moveTo(PEN_X, y); shape.lineTo(PEN_X + 11, y - 6); shape.lineTo(PEN_X + 11, y + 6); shape.close()
        fill.color = red
        canvas.drawPath(shape, fill)
    }

    companion object {
        const val WIDTH = 390f
        const val HEIGHT = 500f
        private const val BORE = 29f
        private const val WALL = 108f
        private const val WALL_WIDTH = 7f
        private const val WALLS_TOP = HEAD - 2
        private const val WALLS_BOTTOM = HEAD + WALL + 2
        private const val EGR_Y = 54f
        private const val GAS = 22
        private const val ROWS_TOP = 96f
        private const val FULL_RPM = 2700f
        private const val LEVELS = 24
        private const val RARE = 12
        /** With load unknown the burn is drawn as for an easy cruise, and nothing turns red with effort. */
        private const val UNKNOWN_LOAD = .3f
    }
}
