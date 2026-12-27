package dev.cardiag.ui.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The see-through car's skin: a small sedan, in metres from the middle of the front axle, x to the car's
 * right, y ahead, z up. Each station along the car is a rounded section. Shaped by hand in website/car.js, which this
 * follows; made once and kept.
 */
internal object CarBody {
    /** Four corners of three numbers for each piece. */
    val corners: DoubleArray
    val normals: DoubleArray
    val middles: DoubleArray
    /** Windows and lamps, paler than the rest. */
    val glass: BooleanArray
    /** The doors on the driver's side: left out, as one looks in there. */
    val door: BooleanArray
    val count: Int

    private const val MIDDLE_Z = .63

    private fun spline(points: Array<DoubleArray>, n: Int): Array<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        for (i in 0 until points.lastIndex) {
            val b = points[i]; val a = points.getOrElse(i - 1) { b }; val d = points[i + 1]; val e = points.getOrElse(i + 2) { d }
            for (k in 0 until n) {
                val t = k / n.toDouble()
                out += DoubleArray(b.size) { j -> .5 * (2 * b[j] + (d[j] - a[j]) * t + (2 * a[j] - 5 * b[j] + 4 * d[j] - e[j]) * t * t + (3 * b[j] - a[j] - 3 * d[j] + e[j]) * t * t * t) }
            }
        }
        out += points.last()
        return out.toTypedArray()
    }

    private fun points(vararg v: Double) = Array(v.size / 2) { doubleArrayOf(v[2 * it], v[2 * it + 1]) }

    private val deck = spline(points(.9, .58, .885, .655, .83, .72, .7, .775, .4, .85, .0, .915, -.3, .95, -.5, .965, -1.2, .97, -2.2, 1.0, -2.9, 1.045, -3.25, 1.06, -3.42, 1.03, -3.5, .93, -3.54, .62), 8)
    private val roof = spline(points(-.42, .95, -.62, 1.075, -.95, 1.27, -1.22, 1.395, -1.6, 1.46, -2.05, 1.445, -2.4, 1.36, -2.75, 1.19, -3.05, 1.05), 8)

    private fun height(line: Array<DoubleArray>, y: Double): Double {
        for (i in 0 until line.lastIndex) if (y <= line[i][0] && y >= line[i + 1][0]) {
            val t = (line[i][0] - y) / (line[i][0] - line[i + 1][0])
            return line[i][1] + (line[i + 1][1] - line[i][1]) * t
        }
        return if (y > line[0][0]) line[0][1] else line.last()[1]
    }

    private fun halfWidth(y: Double) = when {
        y > .02 -> .855 * max(0.0, 1 - ((y - .02) / .885).pow(3)).pow(1 / 2.4)
        y < -2.75 -> .855 * max(0.0, 1 - ((-2.75 - y) / .80).pow(3.4)).pow(1 / 3.0)
        else -> .855
    }

    /** The lower edge, with the arches over the wheels. */
    private fun foot(y: Double): Double {
        for (w in doubleArrayOf(.0, -2.57)) { val d = y - w; if (abs(d) < .375) return .31 + sqrt(.1407 - d * d) }
        return .21 + if (y > .4) (y - .4) * .1 else .0
    }

    private fun power(x: Double, e: Double) = sign(x) * abs(x).pow(e)

    /** [v]: 0 the middle of the bonnet, 1 the widest line, 2 the sill. */
    private fun skin(y: Double, v: Double): DoubleArray {
        val w = halfWidth(y)
        if (v <= 1) {
            val a = (1 - v) * PI / 2
            return doubleArrayOf(w * power(cos(a), .42), y, MIDDLE_Z + max(.0, height(deck, y) - MIDDLE_Z) * power(sin(a), .5))
        }
        val k = v - 1
        val low = min(foot(y), .688)
        val top = max(MIDDLE_Z, low)
        return doubleArrayOf(w * (1 - .05 * k * k), y, top + (low - top) * k)
    }

    private fun cabin(y: Double, v: Double): DoubleArray {
        val a = (1 - v) * PI / 2
        val b = height(deck, y) - .02
        val s = power(sin(a), .62)
        val lean = 1 - .27 * s
        val r = max(b, height(roof, y))
        val w = min(.80, halfWidth(y) - .045) * if (y > -.7) 1 - .10 * (y + .7) / .28 else if (y < -2.6) 1 - .10 * (-2.6 - y) / .45 else 1.0
        return doubleArrayOf(w * power(cos(a), .36) * lean, y, b + (r - b) * s)
    }

    private class Piece(val q: Array<DoubleArray>, val glass: Boolean, val door: Boolean)

    init {
        val ys = doubleArrayOf(.9, .89, .87, .84, .8, .74, .66, .56, .46, .376, .374, .34, .29, .22, .14, .05, -.05, -.14, -.22, -.29, -.34, -.374, -.376, -.45, -.7, -1.0, -1.3, -1.6, -1.9, -2.19, -2.196, -2.23, -2.28, -2.35, -2.43, -2.52, -2.62, -2.71, -2.79, -2.86, -2.91, -2.944, -2.946, -3.05, -3.17, -3.28, -3.37, -3.44, -3.49, -3.52, -3.54)
        val yc = doubleArrayOf(-.42, -.5, -.6, -.72, -.85, -1.0, -1.12, -1.22, -1.4, -1.6, -1.68, -1.9, -2.1, -2.28, -2.4, -2.55, -2.7, -2.85, -3.0)
        val vs = doubleArrayOf(.0, .18, .36, .5, .6, .68, .75, .81, .87, .93, 1.0, 1.25, 1.5, 1.75, 2.0)
        val vc = doubleArrayOf(.0, .25, .45, .58, .67, .75, .82, .9, 1.0)
        val right = ArrayList<Piece>()
        for (i in 0 until ys.lastIndex) for (j in 0 until vs.lastIndex) {
            val a = ys[i]; val b = ys[i + 1]; val m = (a + b) / 2; val v = (vs[j] + vs[j + 1]) / 2
            if (m < -.43 && m > -2.96 && v < .87) continue // the cabin is open below its roof
            val lamp = if (m > .42 && m < .84 && v > .75 && v < .95) true else m < -3.1 && m > -3.5 && v > .6 && v < 1
            right += Piece(arrayOf(skin(a, vs[j]), skin(b, vs[j]), skin(b, vs[j + 1]), skin(a, vs[j + 1])), lamp, m < -.45 && m > -2.7)
        }
        for (i in 0 until yc.lastIndex) for (j in 0 until vc.lastIndex) {
            val a = yc[i]; val b = yc[i + 1]; val m = (a + b) / 2; val v = (vc[j] + vc[j + 1]) / 2
            val front = m > -1.17
            val window = if (front) v < .62 || v > .75 else if (m < -2.4) v < .6 else v > .75 && !(m < -1.6 && m > -1.68)
            right += Piece(arrayOf(cabin(a, vc[j]), cabin(b, vc[j]), cabin(b, vc[j + 1]), cabin(a, vc[j + 1])), window && !(v > .58 && v < .75 && front), m > -2.7 && v > .75)
        }
        val all = right + right.map { p -> Piece(Array(4) { i -> p.q[3 - i].let { doubleArrayOf(-it[0], it[1], it[2]) } }, p.glass, false) }
        count = all.size
        corners = DoubleArray(count * 12) { all[it / 12].q[it / 3 % 4][it % 3] }
        glass = BooleanArray(count) { all[it].glass }
        door = BooleanArray(count) { all[it].door }
        normals = DoubleArray(count * 3)
        middles = DoubleArray(count * 3)
        for ((n, piece) in all.withIndex()) {
            val q = piece.q
            val ax = q[2][0] - q[0][0]; val ay = q[2][1] - q[0][1]; val az = q[2][2] - q[0][2]
            val bx = q[3][0] - q[1][0]; val by = q[3][1] - q[1][1]; val bz = q[3][2] - q[1][2]
            var x = ay * bz - az * by; var y = az * bx - ax * bz; var z = ax * by - ay * bx
            val l = sqrt(x * x + y * y + z * z).let { if (it == .0) 1.0 else it }
            x /= l; y /= l; z /= l
            val cx = q.sumOf { it[0] } / 4; val cy = q.sumOf { it[1] } / 4; val cz = q.sumOf { it[2] } / 4
            val ends = if (cy > .5) 1 else if (cy < -3.2) -1 else 0
            if (x * cx + z * (cz - .6) + y * ends * .5 < 0) { x = -x; y = -y; z = -z }
            normals[3 * n] = x; normals[3 * n + 1] = y; normals[3 * n + 2] = z
            middles[3 * n] = cx; middles[3 * n + 1] = cy; middles[3 * n + 2] = cz
        }
    }
}
