package dev.cardiag.ui.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import dev.cardiag.ui.PaperColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Puts a [CarScene] on a canvas, in drawing units of 390 x 346. The body is some 1,800 pieces, so it is kept as a
 * picture and made again only when the view, the size or the colours change: small and roughly in every frame while the
 * view moves, and finely, beside the screen's thread, once it stands. [knobFace] writes the gear.
 */
internal class CarPainter(colors: PaperColors, knobFace: Typeface?) {
    private val ink = colors.ink.toArgb()
    val paperColor = colors.paper.toArgb()
    private val inks = CarInks(paperColor, ink, colors.soft.toArgb(), colors.red.toArgb(), colors.metal.toArgb(), colors.air.toArgb())
    val scene = CarScene(inks)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 17f; textAlign = Paint.Align.CENTER; typeface = knobFace }
    private val lettersDown = letters.fontMetrics.let { -(it.ascent + it.descent) / 2 }
    private val path = Path()
    private val laid = Paint(Paint.FILTER_BITMAP_FLAG)
    private val whole = RectF(0f, 0f, CarScene.WIDTH, CarScene.HEIGHT)
    private val top = fade(0f, 0f, 0f, FADE)
    private val foot = fade(0f, CarScene.HEIGHT, 0f, CarScene.HEIGHT - FADE)
    private val leftSide = fade(0f, 0f, SIDE_FADE, 0f)
    private val rightSide = fade(CarScene.WIDTH, 0f, CarScene.WIDTH - SIDE_FADE, 0f)

    private var scale = 0f
    private var rough: BodyPicture? = null
    private var fine: BodyPicture? = null
    /** Counts the fine pictures made, so that whoever draws hears of the next one. */
    private var made by mutableIntStateOf(0)

    private fun fade(x: Float, y: Float, toX: Float, toY: Float) = Paint().apply { shader = LinearGradient(x, y, toX, toY, paperColor, paperColor and 0xFFFFFF, Shader.TileMode.CLAMP) }

    /** Call before drawing, with the pixels per drawing unit. */
    fun prepare(pixelsPerUnit: Float) {
        if (pixelsPerUnit == scale) return
        scale = pixelsPerUnit
        fine?.wanted = Float.NaN
        rough = BodyPicture(scene, min(scale / 2, ROUGH_PIXELS))
        fine = BodyPicture(CarScene(inks), scale)
    }

    /**
     * [moves]: the view is on its way, so a fine picture of the body would be out of date at once. [narrow]: there is
     * paper on both sides, and the car runs out into it there too, instead of being cut off.
     */
    fun draw(canvas: Canvas, at: Float, pose: CarPose, moves: Boolean, narrow: Boolean) {
        scene.lay(at, pose)
        val left = scene.carLeft(at)
        for (place in 0 until scene.beforeBody) shape(canvas, scene.shape(place))
        if (left > 0) body(canvas, at, left, moves)
        canvas.drawRect(0f, 0f, CarScene.WIDTH, FADE, top)
        canvas.drawRect(0f, CarScene.HEIGHT - FADE, CarScene.WIDTH, CarScene.HEIGHT, foot)
        if (narrow) {
            canvas.drawRect(0f, 0f, SIDE_FADE, CarScene.HEIGHT, leftSide)
            canvas.drawRect(CarScene.WIDTH - SIDE_FADE, 0f, CarScene.WIDTH, CarScene.HEIGHT, rightSide)
        }
        for (place in scene.beforeBody until scene.count) shape(canvas, scene.shape(place))
        if (scene.knobSeen) knob(canvas, pose)
    }

    private fun shape(canvas: Canvas, i: Int) {
        path.rewind()
        for (c in scene.first[i] until scene.first[i + 1]) {
            var k = scene.from[c]
            val end = scene.from[c + 1]
            path.moveTo(scene.xy[k], scene.xy[k + 1])
            k += 2
            while (k < end) { path.lineTo(scene.xy[k], scene.xy[k + 1]); k += 2 }
            if (scene.closed[c]) path.close()
        }
        if (scene.fillAlpha[i] > 0) { fill.color = see(scene.fills[i], scene.fillAlpha[i]); canvas.drawPath(path, fill) }
        if (scene.strokeAlpha[i] > 0) {
            stroke.color = see(scene.strokes[i], scene.strokeAlpha[i])
            stroke.strokeWidth = scene.width[i]
            stroke.strokeCap = if (scene.square[i]) Paint.Cap.BUTT else Paint.Cap.ROUND
            canvas.drawPath(path, stroke)
        }
    }

    private fun body(canvas: Canvas, at: Float, left: Float, moves: Boolean) {
        made // read here, so that the fine picture is drawn as soon as there is one
        val fine = fine ?: return
        val picture = if (fine.at == at) fine else rough!!.also { it.make(at, finely = false) }
        if (picture !== fine) {
            if (moves) fine.wanted = Float.NaN
            else if (fine.wanted != at) { fine.wanted = at; background.execute { if (fine.make(at, finely = true)) made++ } }
        } else fine.wanted = at // one still waiting to be made must not begin on the picture being shown
        laid.alpha = (left * 255).roundToInt()
        canvas.drawBitmap(picture.bitmap, null, whole, laid)
    }

    private fun knob(canvas: Canvas, pose: CarPose) {
        val known = pose.gear.takeIf { pose.clutch < .5f }
        fill.color = if (known == null) paperColor else ink
        canvas.drawCircle(scene.knobX, scene.knobY, 13f, fill)
        stroke.color = ink
        stroke.strokeWidth = 1.8f
        canvas.drawCircle(scene.knobX, scene.knobY, 13f, stroke)
        fill.color = ink
        if (known == null) { canvas.drawCircle(scene.knobX, scene.knobY, 1.6f, fill); return }
        letters.color = paperColor
        canvas.drawText(GEARS[known], scene.knobX, scene.knobY + lettersDown, letters)
    }

    private fun see(color: Int, alpha: Float) = (color and 0xFFFFFF) or ((alpha * 255).roundToInt().coerceIn(0, 255) shl 24)

    private companion object {
        /** The road and the car run out into the paper over this much at the top and at the foot. */
        const val FADE = 70f
        const val SIDE_FADE = 40f
        /** Pixels for each drawing unit while the view moves: the body is pale and soft, and it does not show. */
        const val ROUGH_PIXELS = 1.2f
        val background = Dispatchers.Default.asExecutor()
        val GEARS = arrayOf("N", "1", "2", "3", "4", "5", "6")
    }
}

/**
 * A picture of the body, [scale] pixels for each drawing unit. Its [scene] and its paints are its own, so that it can be
 * made beside the screen's thread; two are never made of it at once, and it is not drawn meanwhile.
 */
private class BodyPicture(private val scene: CarScene, scale: Float) {
    val bitmap: Bitmap = Bitmap.createBitmap(ceil(CarScene.WIDTH * scale).toInt(), ceil(CarScene.HEIGHT * scale).toInt(), Bitmap.Config.ARGB_8888)
    /** The view it shows; none while it is being made. */
    @Volatile var at = Float.NaN
        private set
    /** The view it is to show next. Another one stops the making of this one. */
    @Volatile var wanted = Float.NaN

    // the inside and the outside are drawn here in turn, each laid on the picture as one pale whole
    private val sketch: Bitmap = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    private val onBitmap = Canvas(bitmap)
    private val onSketch = Canvas(sketch).apply { scale(sketch.width / CarScene.WIDTH, sketch.height / CarScene.HEIGHT) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeWidth = .9f }
    private val laid = Paint()
    private val path = Path()
    private val corners = FloatArray(CarBody.count * 12)
    private val cornerColors = IntArray(CarBody.count * 6)

    /** Whether it now shows [view]; not if another one was wanted before it was done. */
    @Synchronized fun make(view: Float, finely: Boolean): Boolean {
        if (at == view) return true
        if (finely && wanted != view) return false
        at = Float.NaN
        scene.body(view)
        bitmap.eraseColor(Color.TRANSPARENT)
        for (inside in listOf(true, false)) {
            onSketch.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val from = if (inside) 0 else scene.bodyInside
            val until = if (inside) scene.bodyInside else scene.bodyCount
            if (!finely) roughly(from, until) else if (!finely(from, until, view)) return false
            laid.alpha = ((if (inside) INSIDE else OUTSIDE) * 255).roundToInt()
            onBitmap.drawBitmap(sketch, 0f, 0f, laid)
        }
        at = view
        return true
    }

    private fun roughly(from: Int, until: Int) {
        val xy = scene.bodyXy
        var n = 0
        for (f in from until until) for (corner in TRIANGLES) {
            corners[2 * n] = xy[8 * f + 2 * corner]; corners[2 * n + 1] = xy[8 * f + 2 * corner + 1]
            cornerColors[n++] = scene.bodyColor[f]
        }
        fill.color = Color.BLACK
        onSketch.drawVertices(Canvas.VertexMode.TRIANGLES, 2 * n, corners, 0, null, 0, cornerColors, 0, null, 0, 0, fill)
    }

    private fun finely(from: Int, until: Int, view: Float): Boolean {
        val xy = scene.bodyXy
        for (f in from until until) {
            if (wanted != view) return false
            path.rewind()
            path.moveTo(xy[8 * f], xy[8 * f + 1])
            for (k in 1..3) path.lineTo(xy[8 * f + 2 * k], xy[8 * f + 2 * k + 1])
            path.close()
            fill.color = scene.bodyColor[f]; stroke.color = scene.bodyColor[f]
            onSketch.drawPath(path, fill)
            onSketch.drawPath(path, stroke)
        }
        return true
    }

    private companion object {
        const val INSIDE = .09f
        const val OUTSIDE = .3f
        val TRIANGLES = intArrayOf(0, 1, 2, 0, 2, 3)
    }
}
