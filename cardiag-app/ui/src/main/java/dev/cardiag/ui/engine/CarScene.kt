package dev.cardiag.ui.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The four views one swipes through, in their order (D78). */
internal enum class CarView(val title: String) { LOW("Low at the door"), DOOR("Driver’s door"), EYES("Driver’s eyes"), ENGINE("Engine") }

/** How everything in the car stands at one moment. */
internal class CarPose {
    /** How far down, 0 to 1, already eased. */
    var clutch = 0f
    var brake = 0f
    var pedal = 0f
    /** How hard the engine works, 0 to 1; null is not known. */
    var load: Float? = 0f
    /** Where the lever stands: -1 left to 1 right, -1 towards the driver to 1 ahead. */
    var leverX = 0f
    var leverY = 0f
    /** Turns of the crankshaft, as the engine drawing counts them, and how far it went in this frame. */
    var crank = .0
    var swept = 0f
    var hot = 0f
    /** Radians the wheels have turned, and metres of road gone by. */
    var wheel = .0
    var road = .0
    /** 0 is neutral, null is not known. */
    var gear: Int? = null
    var running = false
}

/** The colours a scene is drawn with, as Android has them. */
internal class CarInks(val paper: Int, val ink: Int, val soft: Int, val red: Int, val metal: Int, val air: Int)

/**
 * The see-through car as flat shapes on a sheet of 390 x 346, nearest last: what website/car.js draws, shape for shape
 * (CarSceneTest holds the two together). What works is in ink; the body, the wheels and the road are pale panels without
 * outlines. The pedals and the engine are larger than life, and the gearbox's side is assumed. Knows nothing of Android,
 * and makes nothing new for a frame once its lists have grown.
 */
internal class CarScene(private val inks: CarInks) {
    // ---- what is to be drawn: shape i has the outlines first[i] until first[i + 1], outline c the points from[c] until from[c + 1]
    var count = 0; private set
    var fills = IntArray(ROOM); private set
    var strokes = IntArray(ROOM); private set
    var fillAlpha = FloatArray(ROOM); private set
    var strokeAlpha = FloatArray(ROOM); private set
    var width = FloatArray(ROOM); private set
    /** A line cut off square at its ends, not round. */
    var square = BooleanArray(ROOM); private set
    var first = IntArray(ROOM + 1); private set
    var from = IntArray(4 * ROOM); private set
    var closed = BooleanArray(4 * ROOM); private set
    var xy = FloatArray(32 * ROOM); private set
    /** The order to draw in: the lowest 12 bits are the shape's number. */
    private var order = LongArray(ROOM)
    private var layer = DoubleArray(ROOM)
    private var depth = DoubleArray(ROOM)
    private var outlines = 0

    /** How many of the shapes come before the body is laid over them. */
    var beforeBody = 0; private set
    fun shape(place: Int) = (order[place] and 0xFFF).toInt()

    /** The lever's knob, unless it is behind the eye. */
    var knobX = 0f; private set
    var knobY = 0f; private set
    var knobSeen = false; private set

    // ---- the body, drawn on a sheet of its own: four corners a piece, the inside first
    val bodyXy = FloatArray(CarBody.count * 16)
    val bodyColor = IntArray(CarBody.count * 2)
    var bodyInside = 0; private set
    var bodyCount = 0; private set
    private val bodyOrder = LongArray(CarBody.count)

    /** How much of the car is left on the way to the engine, and how much of the engine drawing has come. */
    fun carLeft(at: Float) = (1 - ramp(at, 2.1, 2.7)).toFloat()
    fun engineDrawn(at: Float) = ramp(at, 2.72, 2.98).toFloat()

    private fun ramp(at: Float, a: Double, b: Double): Double { val k = ((at - a) / (b - a)).coerceIn(.0, 1.0); return k * k * (3 - 2 * k) }

    // ---- the eye
    private var ex = .0; private var ey = .0; private var ez = .0
    private var fx = .0; private var fy = .0; private var fz = .0
    private var rx = .0; private var ry = .0; private var rz = .0
    private var ux = .0; private var uy = .0; private var uz = .0
    private var zoom = .0
    private var middle = .0

    private fun look(at: Float) {
        val i = floor(at).toInt().coerceIn(0, 2)
        val t = if (i == 2) min(1.0, (at - 2) / .74) else at.toDouble() - i
        fun mix(k: Int) = VIEWS[i][k] + (VIEWS[i + 1][k] - VIEWS[i][k]) * t
        ex = mix(0); ey = mix(1); ez = mix(2)
        fx = mix(3) - ex; fy = mix(4) - ey; fz = mix(5) - ez
        zoom = WIDTH / mix(6)
        middle = 215 + mix(7)
        var l = sqrt(fx * fx + fy * fy + fz * fz)
        fx /= l; fy /= l; fz /= l
        rx = fy - fz * .0001; ry = -fx; rz = fx * .0001
        l = sqrt(rx * rx + ry * ry + rz * rz)
        rx /= l; ry /= l; rz /= l
        ux = ry * fz - rz * fy; uy = rz * fx - rx * fz; uz = rx * fy - ry * fx
    }

    private fun depthOf(x: Double, y: Double, z: Double) = (x - ex) * fx + (y - ey) * fy + (z - ez) * fz

    // ---- the points of the outline being made, as the eye has them: right, up, away
    private val px = DoubleArray(MOST_POINTS); private val py = DoubleArray(MOST_POINTS); private val pz = DoubleArray(MOST_POINTS)
    private var n = 0

    private fun p(x: Double, y: Double, z: Double) {
        val a = x - ex; val b = y - ey; val c = z - ez
        px[n] = a * rx + b * ry + c * rz; py[n] = a * ux + b * uy + c * uz; pz[n++] = a * fx + b * fy + c * fz
    }

    private fun behind(): Boolean { for (i in 0 until n) if (pz[i] < NEAR) return true; return false }
    private fun meanDepth(): Double { var z = .0; for (i in 0 until n) z += pz[i]; return z / n }

    // ---- laying shapes down
    private var lay = .0
    /** How much of what is drawn next is there. */
    private var there = 1.0
    /** The depth of a group that is to keep its own order. */
    private var base = Double.NaN
    private var inGroup = 0

    private fun group(depth: Double) { base = depth; inGroup = 0 }
    private fun deep(z: Double) = if (base.isNaN()) z else base - 1e-5 * inGroup++

    private fun begin() {
        if (count + 2 >= fills.size) {
            val room = fills.size * 2
            fills = fills.copyOf(room); strokes = strokes.copyOf(room); fillAlpha = fillAlpha.copyOf(room); strokeAlpha = strokeAlpha.copyOf(room)
            width = width.copyOf(room); square = square.copyOf(room); first = first.copyOf(room + 1); layer = layer.copyOf(room); depth = depth.copyOf(room); order = LongArray(room)
        }
        first[count] = outlines
    }

    private fun open(isClosed: Boolean) {
        if (outlines + 2 >= from.size) { from = from.copyOf(from.size * 2); closed = closed.copyOf(from.size) }
        closed[outlines++] = isClosed
        from[outlines] = from[outlines - 1]
    }

    private fun put(x: Double, y: Double, z: Double) {
        var at = from[outlines]
        if (at + 2 > xy.size) xy = xy.copyOf(xy.size * 2)
        xy[at++] = (WIDTH / 2 + x / z * zoom).toFloat()
        xy[at++] = (middle - y / z * zoom).toFloat()
        from[outlines] = at
    }

    private fun put(i: Int) = put(px[i], py[i], pz[i])

    private fun end(z: Double, fill: Int, fa: Double, stroke: Int, sa: Double, w: Double, cut: Boolean = false) {
        fills[count] = fill; strokes[count] = stroke; fillAlpha[count] = fa.toFloat(); strokeAlpha[count] = sa.toFloat()
        width[count] = w.toFloat(); square[count] = cut; layer[count] = lay; depth[count] = z
        first[++count] = outlines
    }

    /** The points as a line, thinner the further away. What is behind the eye is cut off. */
    private fun line(color: Int, w: Double, alpha: Double = 1.0) {
        val count = n; n = 0
        if (there < .01 || alpha <= 0) return
        var z = .0
        for (i in 0 until count) z += pz[i]
        z /= count
        val order = deep(z)
        begin()
        val none = outlines
        var on = false
        for (i in 1 until count) {
            val a = i - 1
            if (pz[a] < NEAR && pz[i] < NEAR) { on = false; continue }
            if (pz[a] >= NEAR && pz[i] >= NEAR) { if (!on) { open(false); put(a) }; put(i); on = true; continue }
            val t = (NEAR - pz[a]) / (pz[i] - pz[a])
            val mx = px[a] + (px[i] - px[a]) * t; val my = py[a] + (py[i] - py[a]) * t
            if (pz[a] < NEAR) { open(false); put(mx, my, NEAR); put(i); on = true } else { if (!on) { open(false); put(a) }; put(mx, my, NEAR); on = true }
        }
        if (outlines > none) end(order, 0, .0, color, alpha * there, w * max(.55, min(1.5, 1.75 / max(.3, z))))
    }

    private fun line(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double, color: Int, w: Double, alpha: Double = 1.0) { n = 0; p(x0, y0, z0); p(x1, y1, z1); line(color, w, alpha) }

    /** The points as a piece: filled unless [fa] is 0, outlined unless [w] is 0. */
    private fun face(fill: Int, fa: Double, stroke: Int, w: Double, sa: Double = 1.0) {
        val hidden = there < .01 || behind()
        if (!hidden) {
            begin(); open(true)
            for (i in 0 until n) put(i)
            end(deep(meanDepth()), fill, fa * there, stroke, if (w > 0) sa * there else .0, w)
        }
        n = 0
    }

    // lines of one width in metres (or on the screen), laid down as one shape, so that crossings do not darken
    private var linesOk = false; private var linesDepth = .0; private var linesIn = 0; private var linesFrom = 0
    private fun linesBegin() { begin(); linesOk = there >= .01; linesDepth = .0; linesIn = 0; linesFrom = outlines; n = 0 }
    private fun linesNext() {
        if (behind()) linesOk = false
        if (linesOk) { linesDepth += pz[0]; linesIn++; open(false); for (i in 0 until n) put(i) }
        n = 0
    }
    private fun linesEnd(color: Int, w: Double, alpha: Double, onScreen: Boolean = false) {
        if (!linesOk || alpha <= 0) { outlines = linesFrom; return }
        val z = linesDepth / linesIn
        end(deep(z), 0, .0, color, alpha * there, if (onScreen) w else w * zoom / z, cut = true)
    }

    // one pale panel: its pieces are filled as one shape, so no seams show; darker the more it is seen edge on
    private var panelDepth = .0; private var panelTilt = .0; private var panelIn = 0
    private fun panelBegin() { begin(); panelDepth = .0; panelTilt = .0; panelIn = 0; n = 0 }
    private fun panelNext() {
        if (!behind()) {
            val l = n - 1
            val ax = px[2] - px[0]; val ay = py[2] - py[0]; val az = pz[2] - pz[0]
            val bx = px[l] - px[1]; val by = py[l] - py[1]; val bz = pz[l] - pz[1]
            val nx = ay * bz - az * by; val ny = az * bx - ax * bz; val nz = ax * by - ay * bx
            var mx = .0; var my = .0; var mz = .0
            for (i in 0 until n) { mx += px[i] / n; my += py[i] / n; mz += pz[i] / n }
            val size = sqrt(nx * nx + ny * ny + nz * nz).let { if (it == .0) 1.0 else it }
            panelTilt += 1 - abs(nx * mx + ny * my + nz * mz) / size / sqrt(mx * mx + my * my + mz * mz)
            panelDepth += mz
            panelIn++
            var area = .0
            for (i in 0 until n) { val o = (i + 1) % n; area += px[i] / pz[i] * -(py[o] / pz[o]) + px[o] / pz[o] * (py[i] / pz[i]) }
            // the middle of the picture shifts both sums alike, so the sign is that of the outline on the screen
            open(true)
            if (area < 0) for (i in n - 1 downTo 0) put(i) else for (i in 0 until n) put(i)
        }
        n = 0
    }
    private fun panelEnd(alpha: Double) {
        if (panelIn == 0) return
        end(panelDepth / panelIn, inks.ink, min(.9, alpha * (.55 + 1.3 * (panelTilt / panelIn).pow(1.5))) * left, 0, .0, .0)
    }
    private var left = 1.0

    private fun quad(alpha: Double, x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double, x2: Double, y2: Double, z2: Double, x3: Double, y3: Double, z3: Double) {
        panelBegin(); p(x0, y0, z0); p(x1, y1, z1); p(x2, y2, z2); p(x3, y3, z3); panelNext(); panelEnd(alpha)
    }

    // ---- rings of points
    private class Ring { val v = DoubleArray(3 * 40); var n = 0 }
    private val a = Ring(); private val b = Ring()

    private fun Ring.across(x: Double, y: Double, z: Double, r: Double, count: Int = 20): Ring { n = count; for (i in 0 until count) { val w = i / count.toDouble() * 2 * PI; v[3 * i] = x; v[3 * i + 1] = y + r * cos(w); v[3 * i + 2] = z + r * sin(w) }; return this }
    private fun Ring.flat(x: Double, y: Double, z: Double, r: Double, count: Int): Ring { n = count; for (i in 0 until count) { val w = i / count.toDouble() * 2 * PI; v[3 * i] = x + r * cos(w); v[3 * i + 1] = y + r * sin(w); v[3 * i + 2] = z }; return this }
    private fun Ring.steering(r: Double): Ring { n = 36; for (i in 0 until 36) { val w = i / 36.0 * 2 * PI; v[3 * i] = .37 + r * cos(w); v[3 * i + 1] = -.92 + r * .42 * sin(w); v[3 * i + 2] = .93 + r * .9 * sin(w) }; return this }
    private fun Ring.point(i: Int) = p(v[3 * i], v[3 * i + 1], v[3 * i + 2])
    private fun Ring.points() { for (i in 0 until n) point(i) }
    private fun disc(ring: Ring, alpha: Double) { panelBegin(); ring.points(); panelNext(); panelEnd(alpha) }

    private fun hoop(alpha: Double) {
        panelBegin()
        for (i in 0 until a.n) { val j = (i + 1) % a.n; a.point(i); a.point(j); b.point(j); b.point(i); panelNext() }
        panelEnd(alpha)
    }

    private fun shell(x: Double, y: Double, z: Double, x1: Double, y1: Double, z1: Double, alpha: Double) {
        lay = 1.0
        quad(alpha, x, y, z, x1, y, z, x1, y, z1, x, y, z1)
        quad(alpha, x, y1, z, x1, y1, z, x1, y1, z1, x, y1, z1)
        quad(alpha, x, y, z, x, y1, z, x, y1, z1, x, y, z1)
        quad(alpha, x1, y, z, x1, y1, z, x1, y1, z1, x1, y, z1)
        quad(alpha, x, y, z1, x1, y, z1, x1, y1, z1, x, y1, z1)
        lay = 2.0
    }

    /** A wheel of the gearbox in ink, as wide as from [x0] to [x1]. */
    private fun gearWheel(x0: Double, x1: Double, y: Double, z: Double, r: Double, fill: Int, edge: Int, on: Boolean) {
        for (i in 0 until 18) {
            val v = i / 18.0 * 2 * PI; val w = (i + 1) / 18.0 * 2 * PI
            p(x0, y + r * cos(v), z + r * sin(v)); p(x1, y + r * cos(v), z + r * sin(v)); p(x1, y + r * cos(w), z + r * sin(w)); p(x0, y + r * cos(w), z + r * sin(w))
            face(fill, 1.0, if (on) fill else edge, .5, .9)
        }
        for (k in 0..1) { a.across(if (k == 0) x0 else x1, y, z, r, 18).points(); face(fill, 1.0, edge, 1.0) }
    }

    /** A gear that turns idly: a pale disc, no lines. */
    private fun ghost(x0: Double, x1: Double, y: Double, z: Double, r: Double) { a.across(x0, y, z, r); b.across(x1, y, z, r); hoop(.07); disc(if (ex > x0) b else a, .11) }

    // ---- the road and the car
    private fun ground(x0: Double, x1: Double, y0: Double, y1: Double, alpha: Double) {
        n = 0
        p(x0, y0, .0); p(x1, y0, .0); p(x1, y1, .0); p(x0, y1, .0)
        n = 0
        if (there <= .01) return
        begin(); open(true)
        val none = from[outlines]
        var z = .0; var points = 0
        for (i in 0..3) {
            val q = (i + 1) % 4
            if (pz[i] >= NEAR) { put(i); z += pz[i]; points++ }
            if ((pz[i] < NEAR) != (pz[q] < NEAR)) { val t = (NEAR - pz[i]) / (pz[q] - pz[i]); put(px[i] + (px[q] - px[i]) * t, py[i] + (py[q] - py[i]) * t, NEAR); z += NEAR; points++ }
        }
        if (points > 2) end(deep(z / points), inks.ink, alpha * there, 0, .0, .0) else { outlines--; from[outlines] = none }
    }

    private fun road(gone: Double) {
        lay = .0
        val bands = gone % 2; val dashes = gone % 3
        for (y in -10 until 22) { val q = y - bands; val k = 1 - abs(q + .1) / 17; if (k > 0) ground(-1.75, 1.75, q, q + 1, (if (y and 1 != 0) .05 else .02) * k) }
        lay = .5
        for (y in -3 until 8) { val q = y * 3 - dashes; ground(-.06, .06, q, q + 1.5, max(.0, .17 - abs(q) * .008)) }
    }

    /** The side of a wheel that is seen decides what it shows: spokes from outside, the plain back with its brake disc from inside. */
    private fun wheel(x: Double, y: Double, turned: Double, pull: Double) {
        val side = if (ex > x) 1 else -1
        val near = x + .09 * side; val far = x - .09 * side
        a.across(far, y, .3, .3, 30); b.across(near, y, .3, .3, 30); hoop(.035)
        b.across(far, y, .3, .205, 30); hoop(.025)
        a.across(near, y, .3, .3, 30); b.across(near, y, .3, .205, 30); hoop(.1)
        if (side > 0 == x > 0) for (i in 0..4) {
            val w = -turned + i * 1.2566
            fun spoke(r: Double, d: Double) = p(near, y + r * cos(w + d), .3 + r * sin(w + d))
            panelBegin(); spoke(.03, -.9); spoke(.2, -.13); spoke(.2, .13); spoke(.03, .9); panelNext(); panelEnd(.1)
        } else {
            disc(a.across(far, y, .3, .205, 30), .05)
            disc(a.across(x, y, .3, .13, 30), .06)
            disc(a.across(x + .02 * side, y, .3, .045, 30), .1)
        }
        if (pull > .05) { a.across(near, y, .3, .31, 26); a.points(); a.point(0); line(inks.red, 1 + pull * 2.5, .3 + .35 * pull) }
    }

    private fun cabin(at: Float) {
        lay = 1.0
        // the steering wheel: its top leans away from the driver. From the driver's eyes it is only a thin, faint rim
        val e = (at - 1.0).coerceIn(.0, 1.0)
        a.steering(.187); b.steering(.163 + .016 * e); hoop(.075 - .02 * e)
        if (e < .98) {
            val k = 1 - e
            disc(a.steering(.05), .05 * k)
            fun q(x: Double, s: Double) = p(.37 + x, -.92 + s * .42, .93 + s * .9)
            panelBegin()
            q(-.165, .012); q(-.04, .025); q(-.04, -.025); q(-.165, -.012); panelNext()
            q(.165, .012); q(.04, .025); q(.04, -.025); q(.165, -.012); panelNext()
            q(-.014, -.04); q(.014, -.04); q(.012, -.165); q(-.012, -.165); panelNext()
            panelEnd(.05 * k)
            quad(.03 * k, .345, -.9, .93, .395, -.9, .93, .395, -.62, .8, .345, -.62, .8)
        }
        // the dashboard
        panelBegin()
        p(-.72, -.4, .95); p(.72, -.4, .95); p(.7, -.66, .9); p(-.7, -.66, .9); panelNext()
        p(-.7, -.66, .9); p(.7, -.66, .9); p(.7, -.6, .72); p(-.7, -.6, .72); panelNext()
        panelEnd(.025)
        // the driver's seat
        panelBegin()
        p(.145, -1.2, .42); p(.605, -1.2, .42); p(.605, -1.66, .4); p(.145, -1.66, .4); panelNext()
        p(.145, -1.2, .42); p(.605, -1.2, .42); p(.605, -1.2, .3); p(.145, -1.2, .3); panelNext()
        panelEnd(.025)
        quad(.025, .145, -1.66, .4, .605, -1.66, .4, .565, -1.86, 1.0, .185, -1.86, 1.0)
        disc(a.flat(.0, LEVER_Y, .5, .1, 28), .06)
    }

    // ---- the engine: the parts and measures of the engine drawing, in the round. On the way into it the round shapes go flat,
    // and what is too fine for the car comes, so that the drawing meets its like
    private var flat = 1.0
    private fun u(units: Double) = units / 543 // the engine drawing's units, in metres

    /** A round bar along the crankshaft. */
    private fun bar(x0: Double, x1: Double, y: Double, z: Double, r: Double) {
        var dy = ey - y; var dz = ez - z
        val l = hypot(dy, dz)
        dy /= l; dz /= l
        val ny = -dz * r; val nz = dy * r
        p(x0, y + ny, z + nz); p(x1, y + ny, z + nz); p(x1, y - ny, z - nz); p(x0, y - ny, z - nz)
        face(inks.metal, 1.0, inks.ink, .87)
        val x = if (ex > x1) x1 else if (ex < x0) x0 else return
        for (i in 0 until 12) { val w = i / 12.0 * 2 * PI; p(x, y + r * cos(w) * flat, z + r * sin(w)) }
        face(inks.metal, 1.0, inks.ink, .87)
    }

    private val webY = DoubleArray(6); private val webZ = DoubleArray(6)
    private fun webAt(angle: Double, throws: Double, wide: Double) {
        val s = sin(angle); val c = cos(angle)
        val r1 = throws + u(8.0); val r2 = -u(32.0); val narrow = u(8.0)
        fun w(i: Int, r: Double, side: Double) { webY[i] = ENGINE_Y + (r * s + side * c) * flat; webZ[i] = CRANK_Z + r * c - side * s }
        w(0, r1, -narrow); w(1, r1, narrow); w(2, .0, wide * .8); w(3, r2, wide); w(4, r2, -wide); w(5, .0, -wide * .8)
    }

    /** One web of the crankshaft with its counterweight: only the sides that are seen. */
    private fun web(x0: Double, x1: Double) {
        var my = .0; var mz = .0
        for (i in 0..5) { my += webY[i] / 6; mz += webZ[i] / 6 }
        for (i in 0..5) {
            val j = (i + 1) % 6
            var ny = webZ[j] - webZ[i]; var nz = webY[i] - webY[j]
            if (ny * (webY[i] - my) + nz * (webZ[i] - mz) < 0) { ny = -ny; nz = -nz }
            if (ny * (ey - webY[i]) + nz * (ez - webZ[i]) <= 0) continue
            p(x0, webY[i], webZ[i]); p(x1, webY[i], webZ[i]); p(x1, webY[j], webZ[j]); p(x0, webY[j], webZ[j])
            face(inks.metal, 1.0, inks.ink, .87)
        }
        for (k in 0..1) {
            val x = if (k == 0) x0 else x1
            if ((x - (x0 + x1) / 2) * (ex - x) <= 0) continue
            for (i in 0..5) p(x, webY[i], webZ[i])
            face(inks.metal, 1.0, inks.ink, .87)
        }
    }

    // where a cylinder is seen from: its near side runs from facing - 90 to facing + 90 degrees
    private var facing = .0
    private fun arc(x: Double, z: Double, r: Double, start: Double, back: Boolean = false) {
        for (k in 0..8) { val j = if (back) 8 - k else k; val w = facing + start + j / 8.0 * PI; p(x + r * cos(w), ENGINE_Y + r * sin(w) * flat, z) }
    }
    private fun band(x: Double, z0: Double, z1: Double, r: Double, fill: Int) { arc(x, z0, r, -PI / 2); arc(x, z1, r, -PI / 2, back = true); face(fill, 1.0, 0, .0) }
    private fun column(x: Double, z0: Double, z1: Double, r: Double, fill: Int, alpha: Double) { arc(x, z0, r, -PI / 2); arc(x, z1, r, PI / 2); face(fill, alpha, 0, .0) }

    private fun pipe(xl: Double, xr: Double, y: Double, z: Double, otherY: Double, otherZ: Double, side: Double) {
        linesBegin()
        p(xl, y, z); p(xr, y, z); p(xr, otherY, otherZ); linesNext()
        for (x in CYLINDERS) { p(x + side, y, z); p(x + side, ENGINE_Y, HEAD_Z); linesNext() }
    }

    private fun engine(at: Float, pose: CarPose) {
        lay = 2.0
        shell(-.035, ENGINE_Y - .1, .3, .535, ENGINE_Y + .1, HEAD_Z, .03)
        shell(-.035, ENGINE_Y - .1, .742, .535, ENGINE_Y + .1, .84, .05)
        val ink = inks.ink; val paper = inks.paper; val red = inks.red
        val turn = (pose.crank + 1) * 2 * PI
        val cycle = turn / (2 * PI) % 2
        val on = pose.running; val hot = pose.hot.toDouble(); val load = (pose.load ?: 0f).toDouble(); val swept = pose.swept * 2 * PI
        val near = ramp(at, 2.0, 2.74); val d = ramp(at, 2.3, 2.7)
        flat = 1 - ramp(at, 2.25, 2.74)
        fun mix(a: Double, b: Double) = a + (b - a) * near
        val throws = mix(.07, u(29.0)); val rod = mix(.2, u(118.0)); val journal = mix(.0155, u(6.0)); val r = u(27.8); val foot = mix(.5, .536)
        val wall = tint(ink, red, hot * .9); val crown = tint(ink, red, hot * mix(.9, .72)); val warm = tint(paper, red, hot * .52)
        fun pinY(a: Double) = ENGINE_Y + throws * sin(a) * flat
        fun pinZ(a: Double) = CRANK_Z + throws * cos(a)
        fun wristZ(a: Double): Double { val y = throws * sin(a); return pinZ(a) + sqrt(rod * rod - y * y) }

        // the pipes: faint and without outlines in the car; near the engine they get their outlines and fill
        lay = 1.5
        group(9.0)
        val xl = -.13; val xr = .569
        val exhaustZ = mix(.812, .908); val intakeZ = mix(.79, .82); val exhaustY = ENGINE_Y + .075 * (1 - near); val intakeY = ENGINE_Y - .085 * (1 - near)
        for (pass in 0..5) {
            val exhaust = pass < 3
            if (exhaust) pipe(xl, xr, exhaustY, exhaustZ, intakeY, intakeZ, u(14.0)) else pipe(xl, xr, intakeY, intakeZ, mix(intakeY, ENGINE_Y), mix(intakeZ + .001, .871), -u(14.0))
            when (pass % 3) {
                0 -> linesEnd(if (exhaust) tint(ink, red, hot) else ink, u(17.0), (if (exhaust) .11 + .14 * hot else .11) * (1 - d))
                1 -> linesEnd(ink, u(17.0), d)
                else -> linesEnd(if (exhaust) warm else paper, u(14.4), d)
            }
        }
        if (d > 0) {
            linesBegin(); p(xr, ENGINE_Y, .901); p(xr, ENGINE_Y, .827); linesNext(); linesEnd(paper, u(14.4), d)
            linesBegin(); p(xr, ENGINE_Y, .901); p(xr, ENGINE_Y, .864); linesNext(); linesEnd(warm, u(14.4), d)
        }
        lay = 2.0
        for (i in 0..3) {
            val x = CYLINDERS[i]
            val angle = turn + PHASES[i]
            val wrist = wristZ(angle)
            val top = wrist + u(16.0); val low = top - u(35.0)
            val q = ((cycle - TURNS[i] * .5) % 2 + 2) % 2
            group(depthOf(x, ENGINE_Y, .55))
            facing = atan2(ey - ENGINE_Y, ex - x)
            facing += (-PI / 2 - facing) * near
            val tx = -sin(facing); val ty = cos(facing) * flat
            fun to(s: Double, z: Double, y: Double = ENGINE_Y) = p(x + tx * s, y + ty * s, z)

            // the crankshaft: the bar to the next cylinder, two webs with their counterweights, and the pin between them
            bar(if (i == 3) x - u(49.0) else CYLINDERS[i + 1] + u(23.0), x - u(23.0), ENGINE_Y, CRANK_Z, journal)
            if (i == 3) bar(x - u(58.0), x - u(49.0), ENGINE_Y, CRANK_Z, u(20.0))
            // turning fast, they are drawn pale at three places of the frame's turn, as in a photograph
            val many = ((swept - .25) / .35).coerceIn(.0, 1.0)
            for (j in (if (many > 0) 2 else 0) downTo 0) {
                val o = angle - swept * .85 * j / 3
                val y = pinY(o); val z = pinZ(o); val w = wristZ(o)
                webAt(o, throws, mix(.03, u(8.0)))
                there = if (j > 0) .45 * many else 1 - .45 * many
                web(x - u(23.0), x - u(15.0))
                to(-u(4.0), w); to(u(4.0), w); to(u(6.0), z, y); to(-u(6.0), z, y)
                face(paper, 1.0, ink, .87)
                bar(x - u(15.0), x + u(15.0), y, z, mix(.0135, u(6.0)))
                web(x + u(15.0), x + u(23.0))
            }
            there = 1.0
            if (i == 0) { bar(x + u(23.0), x + u(49.0), ENGINE_Y, CRANK_Z, journal); bar(x + u(49.0), x + u(58.0), ENGINE_Y, CRANK_Z, u(20.0)) }

            // the walls: two lines that redden with work; near the engine their thickness, hatched
            if (d > 0) for (s in SIDES) {
                val inner = x + s * u(29.0); val outer = x + s * u(36.0)
                p(inner, ENGINE_Y, .536); p(outer, ENGINE_Y, .536); p(outer, ENGINE_Y, HEAD_Z); p(inner, ENGINE_Y, HEAD_Z)
                face(0, .0, ink, .87, d)
                linesBegin()
                for (k in 0..20) { val h = HEAD_Z - u(5.0 * k); p(if (s < 0) outer else inner, ENGINE_Y, h - u(7.0)); p(if (s < 0) inner else outer, ENGINE_Y, h); linesNext() }
                linesEnd(inks.soft, .7, d, onScreen = true)
                line(outer, ENGINE_Y, HEAD_Z, x + s * u(22.0), ENGINE_Y, HEAD_Z, ink, 1.07, d)
            }
            n = 0
            for (k in 0..16) { val w = k % 16 / 16.0 * 2 * PI; p(x + .054 * cos(w), ENGINE_Y + .054 * sin(w) * flat, HEAD_Z) }
            line(wall, .9 + hot * .7, .7 * (1 - d))
            for (s in SIDES) { n = 0; to(s * .054, HEAD_Z); to(s * .054, foot); line(wall, .9 + hot * 1.5, (.55 + .35 * hot) * (1 - d * (1 - hot))) }
            if (hot > .03) column(x, top, HEAD_Z, r, red, .06 * hot * (1 - d))
            if (on && q < .5) column(x, top, HEAD_Z, r, red, (.1 + .75 * load) * max(.3, 1 - q * 1.5) * .7)

            // while the picture is taken a fast piston moves: solid where it was all the time, pale where it was for a part
            var lowest = wrist; var highest = wrist
            if (swept > .12) for (j in 1..4) { val w = wristZ(angle - swept * .85 * j / 4); lowest = min(lowest, w); highest = max(highest, w) }
            if (highest - lowest > .004) column(x, lowest - u(19.0), highest + u(16.0), r, ink, .2)

            // the piston: a crown that reddens, three rings and the pin that holds the rod
            band(x, low, top, r, ink)
            band(x, top - u(5 + hot * mix(4.0, 6.75)), top, r, crown)
            if (ez > top && flat > .02) {
                for (k in 0 until 16) { val w = k / 16.0 * 2 * PI; p(x + r * cos(w), ENGINE_Y + r * sin(w) * flat, top) }
                face(crown, 1.0, paper, .6, .7 * flat)
            }
            for (down in RINGS) { arc(x, top - u(down), r, -PI / 2); line(paper, .87, mix(.6, 1.0)) }
            val cx = x + r * cos(facing); val cy = ENGINE_Y + r * sin(facing) * flat
            for (k in 0 until 10) { val w = k / 10.0 * 2 * PI; p(cx + tx * u(4.6) * cos(w), cy + ty * u(4.6) * cos(w), wrist - u(6.0) + u(4.6) * sin(w)) }
            face(paper, 1.0, 0, .0)

            // two valves: the inlet opens as the piston draws in, the exhaust as it pushes out; between them, near the engine, the injector
            for (inlet in 1 downTo 0) {
                val opens = if (inlet == 1) 1.0 else .5
                val k = if (on && q > opens && q < opens + .5) sin((q - opens) * 2 * PI) * mix(.02, u(7.0)) else .0
                val vx = x + if (inlet == 1) -u(14.0) else u(14.0)
                fun v(side: Double, h: Double) = p(vx + tx * u(side), ENGINE_Y + ty * u(side), HEAD_Z + u(h) - k)
                n = 0; v(.0, 20.0); v(.0, .0); line(ink, 1.0)
                v(-8.0, -2.0); v(8.0, -2.0); v(2.0, 3.0); v(-2.0, 3.0); face(ink, 1.0, ink, .4)
            }
            if (d > 0) {
                val w = u(1.6)
                p(x - w, ENGINE_Y, HEAD_Z - u(3.0)); p(x + w, ENGINE_Y, HEAD_Z - u(3.0)); p(x + w, ENGINE_Y, HEAD_Z + u(17.0)); p(x - w, ENGINE_Y, HEAD_Z + u(17.0))
                face(if (on && q < .25) red else ink, d, 0, .0)
            }
        }
        base = Double.NaN
    }

    // ---- the way to the wheels
    private fun gearbox(pose: CarPose) {
        lay = 2.0
        val ink = inks.ink
        val apart = .045 * pose.clutch; val open = pose.clutch > .5f
        shell(-.56, ENGINE_Y - .24, .2, -.13, ENGINE_Y + .13, .55, .03)
        gearWheel(-.075, -.05, ENGINE_Y, CRANK_Z, .125, inks.metal, ink, on = false)
        gearWheel(-.108 - apart, -.09 - apart, ENGINE_Y, CRANK_Z, .1, if (open) inks.paper else ink, ink, on = !open)
        line(-.12 - apart, ENGINE_Y, CRANK_Z, -.54, ENGINE_Y, CRANK_Z, ink, 1.6, .35)
        line(-.14, OUT_Y, OUT_Z, -.54, OUT_Y, OUT_Z, ink, 1.6, .35)
        for (i in GEAR_X.indices) {
            val x = GEAR_X[i]
            val on = pose.gear == i + 1 && pose.clutch < .6f
            for (k in 0..1) {
                val y = if (k == 0) ENGINE_Y else OUT_Y; val z = if (k == 0) CRANK_Z else OUT_Z; val r = if (k == 0) GEAR_R[i] else SHAFTS_APART - GEAR_R[i]
                if (on) gearWheel(x - .016, x + .016, y, z, r, ink, inks.paper, on = true) else ghost(x - .016, x + .016, y, z, r)
            }
        }
        line(-.66, .0, .3, .66, .0, .3, ink, 1.8, .35)
        line(-.14, OUT_Y, OUT_Z, -.14, .0, .3, ink, 1.2, .3)
    }

    /** The red line: the engine's work on its way to the wheels, thicker with load, cut where the clutch is. */
    private fun power(pose: CarPose) {
        if (!pose.running) return
        val load = (pose.load ?: return).toDouble()
        val w = 1.5 + 6 * load; val alpha = .35 + .6 * load
        lay = 2.5
        line(.565, ENGINE_Y, CRANK_Z, -.06, ENGINE_Y, CRANK_Z, inks.red, 1 + 2.4 * load, .5 + .4 * load)
        val gear = pose.gear ?: 0
        if (pose.clutch >= .5f || gear == 0) return
        val x = GEAR_X[gear - 1]
        lay = 3.0
        n = 0
        p(-.09, ENGINE_Y, CRANK_Z); p(x, ENGINE_Y, CRANK_Z); p(x, OUT_Y, OUT_Z); p(-.14, OUT_Y, OUT_Z); p(-.14, .0, .3)
        line(inks.red, w, alpha)
        line(-.66, .0, .3, .66, .0, .3, inks.red, w, alpha)
    }

    /** A short stem and a pad that fills with ink as far as it is pressed. */
    private fun pedal(x: Double, w: Double, h: Double, yc: Double, zc: Double, pressed: Double) {
        lay = 3.0
        val t = .6 - .1 * pressed; val y = yc + .055 * pressed; val z = zc - .015 * pressed
        val s = sin(t); val c = cos(t)
        fun q(side: Double, k: Double, d: Double) = p(x + side * w, y + k * h * s + d * c, z + k * h * c - d * s)
        fun pad(d: Double, k: Double, fill: Int, edge: Double) { q(-1.0, -1.0, d); q(1.0, -1.0, d); q(1.0, k, d); q(-1.0, k, d); face(fill, 1.0, inks.ink, edge) }
        n = 0
        q(.0, .6, .02); p(x, yc + .085, zc + h * .8 + .085); line(inks.ink, 2.6)
        lay = 4.0
        pad(.018, 1.0, inks.ink, 1.0)
        pad(.0, 1.0, inks.paper, 1.8)
        if (pressed > .02) { lay = 5.0; pad(-.002, -1 + 2 * pressed, inks.ink, 1.0) }
    }

    /** Puts the whole car, seen from [at] (0 to 3, the places of [CarView]), into the lists above. */
    fun lay(at: Float, pose: CarPose) {
        look(at)
        count = 0; outlines = 0; first[0] = 0; from[0] = 0; n = 0
        left = carLeft(at).toDouble()
        val fades = 1 - ramp(at, 2.3, 2.68)
        val drive = if ((pose.gear ?: 0) != 0 && pose.clutch < .5f) (pose.load ?: 0f).toDouble() else .0
        there = fades
        road(pose.road)
        wheel(-.75, .0, pose.wheel, drive); wheel(-.75, -2.57, pose.wheel, .0); wheel(.75, -2.57, pose.wheel, .0); wheel(.75, .0, pose.wheel, drive)
        cabin(at)
        there = 1.0
        engine(at, pose)
        there = fades
        gearbox(pose)
        power(pose)
        lay = 3.0
        val kx = pose.leverX * .065; val ky = LEVER_Y + pose.leverY * .075
        line(.0, LEVER_Y, .46, kx, ky, .74, inks.ink, 3.4)
        pedal(.17, .054, .042, PEDAL_Y, .275, pose.clutch.toDouble())
        pedal(.37, .058, .042, PEDAL_Y, .275, pose.brake.toDouble())
        pedal(.543, .035, .08, PEDAL_Y + .035, .25, pose.pedal.toDouble())
        there = 1.0
        n = 0
        p(kx, ky, .74); n = 0
        knobSeen = pz[0] >= NEAR
        if (knobSeen) { knobX = (WIDTH / 2 + px[0] / pz[0] * zoom).toFloat(); knobY = (middle - py[0] / pz[0] * zoom).toFloat() }

        beforeBody = 0
        for (i in 0 until count) {
            if (layer[i] <= 1) beforeBody++
            order[i] = ((layer[i] * 2).roundToInt().toLong() shl 56) or (((64 - depth[i]) * DEPTH_STEPS).toLong() shl 12) or i.toLong()
        }
        order.sort(0, count)
    }

    /** Puts the body, seen from [at], into its own lists. It does not depend on the pose. */
    fun body(at: Float) {
        look(at)
        val night = (inks.paper shr 16 and 0xFF) < (inks.ink shr 16 and 0xFF)
        var out = 0
        for (inner in 1 downTo 0) {
            var seen = 0
            for (f in 0 until CarBody.count) {
                val x = ex - CarBody.middles[3 * f]; val y = ey - CarBody.middles[3 * f + 1]; val z = ez - CarBody.middles[3 * f + 2]
                val facesUs = CarBody.normals[3 * f] * x + CarBody.normals[3 * f + 1] * y + CarBody.normals[3 * f + 2] * z
                if (facesUs < 0 != (inner == 1) || inner == 0 && CarBody.door[f]) continue
                n = 0
                for (k in 0..3) p(CarBody.corners[12 * f + 3 * k], CarBody.corners[12 * f + 3 * k + 1], CarBody.corners[12 * f + 3 * k + 2])
                if (behind()) continue
                bodyOrder[seen++] = (((64 - sqrt(x * x + y * y + z * z)) * DEPTH_STEPS).toLong() shl 12) or f.toLong()
            }
            n = 0
            bodyOrder.sort(0, seen)
            for (i in 0 until seen) {
                val f = (bodyOrder[i] and 0xFFF).toInt()
                val x = ex - CarBody.middles[3 * f]; val y = ey - CarBody.middles[3 * f + 1]; val z = ez - CarBody.middles[3 * f + 2]
                val nx = CarBody.normals[3 * f]; val ny = CarBody.normals[3 * f + 1]; val nz = CarBody.normals[3 * f + 2]
                val straight = abs(nx * x + ny * y + nz * z) / sqrt(x * x + y * y + z * z)
                val lit = max(.0, (nx * .35 + ny * .25 + nz) / SUN)
                val edge = (1 - straight).pow(2.2)
                var k = if (night) .16 + .34 * lit + .5 * edge else .12 + .5 * (1 - lit) + .3 * edge
                if (CarBody.glass[f]) k *= .6
                bodyColor[out] = if (CarBody.glass[f]) glassy(min(1.0, k)) else tint(inks.paper, inks.ink, min(1.0, k))
                for (c in 0..3) p(CarBody.corners[12 * f + 3 * c], CarBody.corners[12 * f + 3 * c + 1], CarBody.corners[12 * f + 3 * c + 2])
                for (c in 0..3) { bodyXy[8 * out + 2 * c] = (WIDTH / 2 + px[c] / pz[c] * zoom).toFloat(); bodyXy[8 * out + 2 * c + 1] = (middle - py[c] / pz[c] * zoom).toFloat() }
                n = 0
                out++
            }
            if (inner == 1) bodyInside = out
        }
        bodyCount = out
    }

    /** From paper to the colour of glass, which is itself a mixture and not a whole number. */
    private fun glassy(k: Double): Int {
        fun part(shift: Int): Int { val a = inks.paper shr shift and 0xFF; val m = (inks.ink shr shift and 0xFF) * .45 + (inks.air shr shift and 0xFF) * .55; return (a + (m - a) * k).roundToInt() shl shift }
        return (0xFF shl 24) or part(16) or part(8) or part(0)
    }

    private fun tint(a: Int, b: Int, k: Double): Int {
        fun part(shift: Int): Int { val x = a shr shift and 0xFF; return (x + ((b shr shift and 0xFF) - x) * k).roundToInt() shl shift }
        return (0xFF shl 24) or part(16) or part(8) or part(0)
    }

    companion object {
        const val WIDTH = 390f
        const val HEIGHT = 346f
        private const val ROOM = 640
        private const val MOST_POINTS = 40
        private const val NEAR = .12
        private const val DEPTH_STEPS = 68719476736.0 // 2^36
        // the engine stands further ahead than in the real car, for depth. The pedals are where a real car has them
        private const val ENGINE_Y = .38
        private const val PEDAL_Y = -.5
        private const val LEVER_Y = -.93
        private const val CRANK_Z = .418
        private const val HEAD_Z = .735
        private const val OUT_Y = ENGINE_Y - .13
        private const val OUT_Z = .378
        private val SHAFTS_APART = hypot(ENGINE_Y - OUT_Y, CRANK_Z - OUT_Z)
        private val SUN = sqrt(.35 * .35 + .25 * .25 + 1)
        /** Where each view's eye is, what it looks at, how wide it sees, and how far the picture is moved. */
        private val VIEWS = arrayOf(
            doubleArrayOf(1.36, -1.9, .8, .06, -.25, .49, .98, -34.0),
            doubleArrayOf(1.46, -1.9, 1.44, .05, -.14, .52, .95, -42.0),
            doubleArrayOf(.32, -1.8, 1.6, .2, -.2, .36, .86, -42.0),
            doubleArrayOf(.259, -.72, .55, .259, .38, .55, .653, 9.5),
        )
        // cylinder 1 is on the car's right; they fire 1-3-4-2
        private val CYLINDERS = doubleArrayOf(.46, .32, .18, .04)
        private val PHASES = doubleArrayOf(.0, PI, PI, .0)
        private val TURNS = intArrayOf(0, 3, 1, 2)
        private val GEAR_X = doubleArrayOf(-.19, -.248, -.306, -.364, -.422, -.48)
        private val GEAR_R = doubleArrayOf(.034, .048, .063, .074, .083, .09)
        private val RINGS = doubleArrayOf(5.0, 9.5, 14.0)
        private val SIDES = doubleArrayOf(-1.0, 1.0)
    }
}
