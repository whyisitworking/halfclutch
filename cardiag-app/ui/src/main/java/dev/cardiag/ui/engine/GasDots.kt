package dev.cardiag.ui.engine

import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.ui.engine.EngineMotion.HEAD
import kotlin.math.hypot
import kotlin.random.Random

/** Short streaks ready to draw in one go, each from where it was to where it is: x0, y0, x1, y1, … */
internal class DotSet(capacity: Int) {
    val xy = FloatArray(capacity * 4)
    var count = 0
        internal set

    internal fun add(fromX: Float, fromY: Float, x: Float, y: Float) {
        xy[count * 4] = fromX
        xy[count * 4 + 1] = fromY
        // a streak of no length at all might not be drawn, so a dot that stands still is a hair long
        xy[count * 4 + 2] = if (x == fromX && y == fromY) x + .01f else x
        xy[count * 4 + 3] = y
        count++
    }
}

/**
 * The gas in the pipes. Air waits at a closed intake valve; exhaust leaves only through an open one;
 * some of it turns back through the EGR valve when that is open. Each dot is drawn as far as it went
 * while the camera's shutter was open, so fast gas streaks as the moving parts blur.
 */
internal class GasDots(seed: Int, private val cylinders: Cylinders) {
    /** Drawn over the exhaust pipe but under the intake pipe. */
    val exhaust = DotSet(COUNT)
    val egrBehind = DotSet(COUNT)

    /** Drawn over the intake pipe. */
    val air = DotSet(COUNT)
    val egrFront = DotSet(COUNT)

    private val random = Random(seed)
    private val leg = IntArray(COUNT) { it % 2 }
    private val cylinder = IntArray(COUNT) { it % cylinders.count }
    private val travelled = FloatArray(COUNT) { random.nextFloat() * 200 }
    private val offX = FloatArray(COUNT) { (random.nextFloat() * 2 - 1) * 4.6f }
    private val offY = FloatArray(COUNT) { (random.nextFloat() * 2 - 1) * 4.6f }
    private val pace = FloatArray(COUNT) { .8f + random.nextFloat() * .4f }
    // where each dot was before the last step, to draw its streak
    private val wasLeg = leg.copyOf()
    private val wasCylinder = cylinder.copyOf()
    private val wasTravelled = travelled.copyOf()
    private val from = FloatArray(2)
    /** Into each cylinder, out of it, and back round through the EGR valve into the one [Cylinders.across] from it. */
    private val paths = arrayOf(INTO, OUT_OF, Array(CYLINDER_X.size) { egrPath(it, cylinders.across(it)) })
    private val point = FloatArray(2)

    init { collect() }

    /** Moves the dots on. With [rpm] 0 nothing moves. */
    fun step(dtSeconds: Float, rpm: Float, egr: Float, crankTurns: Double) {
        if (rpm <= RUNNING_RPM) return
        val dt = dtSeconds.coerceIn(0f, .05f)
        val speed = speed(rpm, cylinders.count)
        leg.copyInto(wasLeg); cylinder.copyInto(wasCylinder); travelled.copyInto(wasTravelled)
        for (i in 0 until COUNT) {
            if (leg[i] != IN && travelled[i] <= 0 && open(crankTurns, cylinder[i], EngineMotion.EXHAUST_OPENS) < .2f) continue
            val path = paths[leg[i]][cylinder[i]]
            val end = if (leg[i] == OUT) path.length else path.length - 4
            travelled[i] += speed * pace[i] * dt
            if (travelled[i] < end) continue
            if (leg[i] == OUT) {
                leg[i] = IN
                cylinder[i] = random.nextInt(cylinders.count)
                travelled[i] = 0f
                continue
            }
            val into = if (leg[i] == EGR) cylinders.across(cylinder[i]) else cylinder[i]
            if (open(crankTurns, into, EngineMotion.INTAKE_OPENS) < .15f) {
                travelled[i] = end // waits at the valve
                continue
            }
            leg[i] = if (random.nextFloat() < egr * .75f) EGR else OUT
            cylinder[i] = into
            travelled[i] = -random.nextFloat() * 12
        }
        collect()
    }

    private fun open(crankTurns: Double, cylinder: Int, opensAt: Float) =
        EngineMotion.lift(cylinders.firing(crankTurns, cylinder), opensAt)

    private fun collect() {
        exhaust.count = 0; egrBehind.count = 0; air.count = 0; egrFront.count = 0
        for (i in 0 until COUNT) {
            if (travelled[i] < 0) continue
            paths[leg[i]][cylinder[i]].at(travelled[i], point)
            val behind = point[1] <= EXHAUST_Y + 12
            val set = when (leg[i]) {
                IN -> air
                OUT -> exhaust
                else -> if (behind) egrBehind else egrFront
            }
            // only along the same path: a dot that turned the corner into another one starts afresh
            val same = leg[i] == wasLeg[i] && cylinder[i] == wasCylinder[i] && wasTravelled[i] >= 0
            val streak = if (same) (travelled[i] - wasTravelled[i]).coerceAtLeast(0f) * EngineMotion.SHUTTER else 0f
            paths[leg[i]][cylinder[i]].at(travelled[i] - streak, from)
            // gas still rising from its own exhaust valve is in the exhaust pipe, whichever way it goes next
            set.add(from[0] + offX[i], from[1] + offY[i], point[0] + offX[i], point[1] + offY[i])
        }
    }

    private class Path(private vararg val corners: Float) {
        val length: Float
        init {
            var sum = 0f
            for (i in 2 until corners.size step 2) sum += hypot(corners[i] - corners[i - 2], corners[i + 1] - corners[i - 1])
            length = sum
        }

        fun at(distance: Float, out: FloatArray) {
            var left = distance
            var i = 2
            while (true) {
                val x0 = corners[i - 2]; val y0 = corners[i - 1]
                val dx = corners[i] - x0; val dy = corners[i + 1] - y0
                val part = hypot(dx, dy)
                if (left <= part || i + 2 >= corners.size) {
                    val k = (left / part).coerceIn(0f, 1f)
                    out[0] = x0 + dx * k
                    out[1] = y0 + dy * k
                    return
                }
                left -= part
                i += 2
            }
        }
    }

    companion object {
        const val COUNT = 190
        const val EXHAUST_Y = 30f
        const val INTAKE_Y = 78f
        const val EGR_X = 363.5f
        /** The drawing has room for four cylinders; an engine with another number is refused (D43). */
        val CYLINDER_X = floatArrayOf(76f, 152f, 228f, 304f)

        /**
         * Drawing units a second. A piston moves two strokes of twice the throw each turn; each
         * cylinder draws in for half a turn of every two, so on average [cylinders] / 4 of them are
         * drawing in at once, and the air in the shared pipe moves that much faster or slower than a
         * piston. Shown at [SHARE] of that, as the user chose from a demo (D42, D43).
         */
        fun speed(rpm: Float, cylinders: Int) = rpm / EngineMotion.SLOWED / 60 * PISTON_PER_TURN * cylinders / STROKES * SHARE

        /** Two strokes, each twice the crank's throw. */
        private const val PISTON_PER_TURN = 4 * EngineMotion.THROW

        /** Of the four, a cylinder draws in during one. */
        private const val STROKES = 4

        /** All of it was too fast to follow; a quarter of it, as in D41, too slow. */
        private const val SHARE = .5f

        private const val IN = 0
        private const val OUT = 1
        private const val EGR = 2
        private const val EDGE = -8f
        private const val VALVE_Y = HEAD - 6
        private val INTO = Array(CYLINDER_X.size) { Path(EDGE, INTAKE_Y, CYLINDER_X[it] - 14, INTAKE_Y, CYLINDER_X[it] - 14, VALVE_Y) }
        private val OUT_OF = Array(CYLINDER_X.size) { Path(CYLINDER_X[it] + 14, VALVE_Y, CYLINDER_X[it] + 14, EXHAUST_Y, EDGE, EXHAUST_Y) }

        private fun egrPath(from: Int, into: Int): Path {
            val x = CYLINDER_X[into] - 14
            return Path(CYLINDER_X[from] + 14, VALVE_Y, CYLINDER_X[from] + 14, EXHAUST_Y, EGR_X, EXHAUST_Y, EGR_X, INTAKE_Y, x, INTAKE_Y, x, VALVE_Y)
        }
    }
}
