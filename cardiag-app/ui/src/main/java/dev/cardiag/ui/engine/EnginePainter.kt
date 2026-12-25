package dev.cardiag.ui.engine

import dev.cardiag.live.RUNNING_RPM
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.ui.PaperColors
import dev.cardiag.ui.engine.EngineMotion.CRANK_Y
import dev.cardiag.ui.engine.EngineMotion.HEAD
import dev.cardiag.ui.engine.GasDots.Companion.CYLINDER_X
import dev.cardiag.ui.engine.GasDots.Companion.EGR_X
import dev.cardiag.ui.engine.GasDots.Companion.EXHAUST_Y
import dev.cardiag.ui.engine.GasDots.Companion.INTAKE_Y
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
 * Draws the engine exactly as website/page.html does, on a plain Android canvas,
 * so the same code can move to a SurfaceView if Compose ever proves too slow. Everything is in
 * drawing units, 390 x 500. Paints, paths and arrays are reused from frame to frame, and dots go out
 * in batches.
 */
internal class EnginePainter(colors: PaperColors) {
    private val ink = colors.ink.toArgb()
    private val red = colors.red.toArgb()
    private val soft = colors.soft.toArgb()
    private val metal = colors.metal.toArgb()
    private val air = colors.air.toArgb()
    private val paperColor = colors.paper.toArgb()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val paperFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = paperColor }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val paperStroke = Paint(stroke).apply { color = paperColor }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val outline = Paint(Paint.FILTER_BITMAP_FLAG)
    private val exhaustPipe = Path()
    private val intakePipe = Path()
    private val rod = Path()
    private val valve = Path()
    private val piston = Path()
    private val pistonCorners = floatArrayOf(1f, 1f, 1f, 1f, 3f, 3f, 3f, 3f)
    private val hatching: FloatArray
    private val points = FloatArray(GAS * 2)

    // The walls and their hatching never move, so each is drawn once and reused as a mask that takes the colour of the moment.
    private var walls: Bitmap? = null
    private var wallHatching: Bitmap? = null
    /** Pixels per drawing unit, from [prepare]. */
    private var scale = 1f
    /** Where the screen's left edge falls: the pipes and the paper run off it. */
    private var edge = 0f
    private var wallsScale = 0f
    private val wallsAt = RectF(0f, WALLS_TOP, WIDTH, WALLS_BOTTOM)
    private val gasX = Array(CYLINDER_X.size) { FloatArray(GAS) }
    private val gasY = Array(CYLINDER_X.size) { FloatArray(GAS) }
    private var left = Float.NaN
    init {
        val random = Random(3)
        for (c in CYLINDER_X.indices) for (i in 0 until GAS) { gasX[c][i] = random.nextFloat() * 2 - 1; gasY[c][i] = random.nextFloat() }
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

    /** Call before drawing, with the pixels per drawing unit and where the screen's left edge falls. */
    fun prepare(pixelsPerUnit: Float, edgeAt: Float) {
        scale = pixelsPerUnit
        edge = edgeAt
    }

    private fun prepareWalls() {
        if (scale == wallsScale || scale <= 0) return
        wallsScale = scale
        wallHatching = mask { canvas ->
            stroke.strokeWidth = .7f
            canvas.drawLines(hatching, stroke)
        }
        walls = mask { canvas ->
            stroke.strokeWidth = 1.3f
            for (x in CYLINDER_X) for (x0 in floatArrayOf(x - BORE - WALL_WIDTH, x + BORE)) canvas.drawRect(x0, HEAD, x0 + WALL_WIDTH, HEAD + WALL, stroke)
        }
    }

    private fun mask(draw: (Canvas) -> Unit): Bitmap {
        val w = ceil(WIDTH * scale).toInt()
        val h = ceil((WALLS_BOTTOM - WALLS_TOP) * scale).toInt()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8).also { picture ->
            val canvas = Canvas(picture)
            canvas.scale(w / WIDTH, h / (WALLS_BOTTOM - WALLS_TOP))
            canvas.translate(0f, -WALLS_TOP)
            stroke.color = 0xFF000000.toInt()
            draw(canvas)
        }
    }

    private fun Canvas.mask(picture: Bitmap?, color: Int) {
        outline.color = color
        picture?.let { drawBitmap(it, null, wallsAt, outline) }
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
        dot.strokeWidth = 2.9f
        drawLines(set.xy, 0, set.count * 4, dot)
    }

    /**
     * The whole engine. [turned] is how far the crank went since the last frame: at high revs the
     * frame is averaged over several moments, as a camera would, so the motion stays smooth.
     * [hot] is how red its metal is, and [gasHot] how white the exhaust in it.
     */
    fun engine(canvas: Canvas, s: LiveSnapshot, crank: Double, turned: Double, shakeX: Float, shakeY: Float, cylinders: Cylinders, dots: GasDots, hot: Float, gasHot: Float = hot) {
        val leftEdge = edge
        buildPipes(leftEdge)
        prepareWalls()
        val on = (s.engine ?: 0f) > RUNNING_RPM
        val effort = s.effort ?: 0f
        canvas.save()
        canvas.translate(shakeX, shakeY)
        val moments = ceil(turned * MOMENTS_PER_TURN).toInt().coerceIn(1, MOST_MOMENTS)
        for (j in 0 until moments) {
            // each older moment is laid over the rest at 1/n, which leaves the true average
            if (j > 0) {
                canvas.saveLayerAlpha(leftEdge - 4, 0f, WIDTH - leftEdge + 4, ENGINE_BOTTOM, 255 / (j + 1))
                canvas.drawRect(leftEdge - 4, 0f, WIDTH - leftEdge + 4, ENGINE_BOTTOM, paperFill)
            }
            moment(canvas, on, crank - turned * EngineMotion.SHUTTER * j / moments, cylinders, dots, effort, hot, gasHot, s.egr)
            if (j > 0) canvas.restore()
        }
        canvas.restore()
    }

    private fun moment(canvas: Canvas, on: Boolean, crank: Double, cylinders: Cylinders, dots: GasDots, effort: Float, hot: Float, gasHot: Float, egr: Float?) {
        // the exhaust pipe pulses as each cylinder empties into it
        var kick = 0f
        for (c in CYLINDER_X.indices) {
            val f = cylinders.firing(crank, c)
            if (f > .25f && f < .5f) kick = max(kick, 1 - (f - .25f) * 4)
        }
        val warm = blend(paperColor, red, hot * .8f * (.72f + .28f * kick))
        stroke.strokeWidth = 17f
        stroke.color = ink
        canvas.drawPath(exhaustPipe, stroke)
        stroke.strokeWidth = 14.4f
        stroke.color = warm
        canvas.drawPath(exhaustPipe, stroke)
        if (on) { canvas.dots(dots.exhaust, blend(ink, WHITE, gasHot * .9f)); canvas.dots(dots.egrBehind, red) }
        stroke.strokeWidth = 17f
        stroke.color = ink
        canvas.drawPath(intakePipe, stroke)
        paperStroke.strokeWidth = 14.4f
        canvas.drawPath(intakePipe, paperStroke)
        canvas.drawRect(EGR_X - 7.2f, EXHAUST_Y + 4, EGR_X + 7.2f, INTAKE_Y, paperFill)
        fill.color = warm
        canvas.drawRect(EGR_X - 7.2f, EXHAUST_Y + 4, EGR_X + 7.2f, EXHAUST_Y + 24, fill)
        canvas.line(EGR_X - 7.9f, EXHAUST_Y + 8, EGR_X - 7.9f, INTAKE_Y - 8, 1.3f, ink)
        canvas.line(EGR_X + 7.9f, EXHAUST_Y, EGR_X + 7.9f, INTAKE_Y, 1.3f, ink)
        if (on) { canvas.dots(dots.air, air); canvas.dots(dots.egrFront, red) }

        // the EGR valve's plate: flat when closed, upright when open
        val turn = ((egr ?: 0f) / .5f).coerceIn(0f, 1f) * PI.toFloat() / 2
        canvas.line(EGR_X - 7 * cos(turn), EGR_Y - 7 * sin(turn), EGR_X + 7 * cos(turn), EGR_Y + 7 * sin(turn), 3f, red)
        fill.color = ink
        canvas.drawCircle(EGR_X, EGR_Y, 2f, fill)

        canvas.box(CYLINDER_X[0] - 49, CRANK_Y - 6, 26f, 12f)
        canvas.box(CYLINDER_X[0] - 58, CRANK_Y - 20, 9f, 40f)
        for (c in 0 until CYLINDER_X.lastIndex) canvas.box(CYLINDER_X[c] + 23, CRANK_Y - 6, 30f, 12f)
        canvas.box(CYLINDER_X.last() + 23, CRANK_Y - 6, 26f, 12f)
        canvas.box(CYLINDER_X.last() + 49, CRANK_Y - 20, 9f, 40f)
        canvas.mask(wallHatching, soft)
        canvas.mask(walls, ink)
        for (c in CYLINDER_X.indices) cylinder(canvas, c, cylinders.firing(crank, c), on, effort, hot)
    }

    private fun cylinder(canvas: Canvas, c: Int, f: Float, on: Boolean, effort: Float, hot: Float) {
        val x = CYLINDER_X[c]
        val pinY = EngineMotion.crankPinY(f)
        val wristY = EngineMotion.pistonPinY(f)
        val crown = EngineMotion.crownY(f)

        // the same dots are squeezed by the piston, so compression can be seen
        val burn = if (on && f < .25f) exp(-f * (9 - 6 * hot)) * (.42f + .58f * max(hot, effort)) else 0f
        if (burn > .004f) {
            fill.color = see(red, burn)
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
            dot.strokeWidth = 2.8f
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
        piston.rewind()
        piston.addRoundRect(pl, crown, pr, crown + 35, pistonCorners, Path.Direction.CW)
        canvas.drawPath(piston, fill)
        fill.color = blend(ink, red, max(hot, burn * .9f))
        canvas.drawRect(pl, crown, pr, crown + 5 + hot * 9, fill)
        if (hot > .02f) {
            // the hot walls above the piston
            val glow = see(red, hot * .8f)
            canvas.line(x - BORE - 1.5f, HEAD + 1, x - BORE - 1.5f, crown, 3f, glow)
            canvas.line(x + BORE + 1.5f, HEAD + 1, x + BORE + 1.5f, crown, 3f, glow)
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

    private fun see(color: Int, alpha: Float) = (color and 0xFFFFFF) or ((alpha * 255).roundToInt().coerceIn(0, 255) shl 24)

    /** Mixes two solid colours without making anything. */
    private fun blend(a: Int, b: Int, amount: Float): Int {
        val k = amount.coerceIn(0f, 1f)
        fun part(shift: Int): Int {
            val from = a shr shift and 0xFF
            return (from + ((b shr shift and 0xFF) - from) * k).roundToInt() shl shift
        }
        return (0xFF shl 24) or part(16) or part(8) or part(0)
    }

    companion object {
        const val WIDTH = 390f
        private const val BORE = 29f
        private const val WALL = 108f
        private const val WALL_WIDTH = 7f
        private const val WALLS_TOP = HEAD - 2
        private const val WALLS_BOTTOM = HEAD + WALL + 2
        private const val EGR_Y = 54f
        private const val GAS = 22
        private const val WHITE = -1
        /** The engine alone is drawn between these. */
        const val ENGINE_TOP = 14f
        const val ENGINE_BOTTOM = 346f
        private const val MOMENTS_PER_TURN = 26
        private const val MOST_MOMENTS = 7
    }
}
