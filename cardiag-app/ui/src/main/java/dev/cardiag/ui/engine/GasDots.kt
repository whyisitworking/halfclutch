package dev.cardiag.ui.engine

import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.ui.engine.EngineMotion.HEAD
import kotlin.math.hypot
import kotlin.random.Random

/** Points ready to draw in one go: x0, y0, x1, y1, … */
internal class DotSet(capacity: Int) {
    val xy = FloatArray(capacity * 2)
    var count = 0
        internal set

    internal fun add(x: Float, y: Float) {
        xy[count * 2] = x
        xy[count * 2 + 1] = y
        count++
    }
}

/**
 * The gas in the pipes. Air waits at a closed intake valve; exhaust leaves only through an open one;
 * some of it turns back through the EGR valve when that is open.
 */
internal class GasDots(seed: Int) {
    /** Drawn over the exhaust pipe but under the intake pipe. */
    val exhaust = DotSet(COUNT)
    val egrBehind = DotSet(COUNT)

    /** Drawn over the intake pipe. */
    val air = DotSet(COUNT)
    val egrFront = DotSet(COUNT)

    private val random = Random(seed)
    private val leg = IntArray(COUNT) { it % 2 }
    private val cylinder = IntArray(COUNT) { it % 4 }
    private val travelled = FloatArray(COUNT) { random.nextFloat() * 200 }
    private val offX = FloatArray(COUNT) { (random.nextFloat() * 2 - 1) * 4.6f }
    private val offY = FloatArray(COUNT) { (random.nextFloat() * 2 - 1) * 4.6f }
    private val pace = FloatArray(COUNT) { .8f + random.nextFloat() * .4f }
    private val point = FloatArray(2)

    init { collect() }

    /** Moves the dots on. With [rpm] 0 nothing moves. */
    fun step(dtSeconds: Float, rpm: Float, egr: Float, crankTurns: Double) {
        if (rpm <= RUNNING_RPM) return
        val dt = dtSeconds.coerceIn(0f, .05f)
        val speed = speed(rpm)
        for (i in 0 until COUNT) {
            if (leg[i] != IN && travelled[i] <= 0 && open(crankTurns, cylinder[i], EngineMotion.EXHAUST_OPENS) < .2f) continue
            val path = PATHS[leg[i]][cylinder[i]]
            val end = if (leg[i] == OUT) path.length else path.length - 4
            travelled[i] += speed * pace[i] * dt
            if (travelled[i] < end) continue
            if (leg[i] == OUT) {
                leg[i] = IN
                cylinder[i] = random.nextInt(4)
                travelled[i] = 0f
                continue
            }
            val into = if (leg[i] == EGR) (cylinder[i] + 2) % 4 else cylinder[i]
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
        EngineMotion.lift(EngineMotion.firing(crankTurns, cylinder), opensAt)

    private fun collect() {
        exhaust.count = 0; egrBehind.count = 0; air.count = 0; egrFront.count = 0
        for (i in 0 until COUNT) {
            if (travelled[i] < 0) continue
            PATHS[leg[i]][cylinder[i]].at(travelled[i], point)
            val behind = point[1] <= EXHAUST_Y + 12
            val set = when (leg[i]) {
                IN -> air
                OUT -> exhaust
                else -> if (behind) egrBehind else egrFront
            }
            // gas still rising from its own exhaust valve is in the exhaust pipe, whichever way it goes next
            set.add(point[0] + offX[i], point[1] + offY[i])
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
        val CYLINDER_X = floatArrayOf(76f, 152f, 228f, 304f)

        /** Drawing units a second: in step with the pistons, so twice the engine speed is twice the air's (D41). */
        fun speed(rpm: Float) = rpm / EngineMotion.SLOWED * AIR_PER_SLOWED_RPM

        /** As fast at the red zone as it was before D41. */
        private const val AIR_PER_SLOWED_RPM = .42f

        private const val IN = 0
        private const val OUT = 1
        private const val EGR = 2
        private const val EDGE = -8f
        private const val VALVE_Y = HEAD - 6
        private val PATHS = arrayOf(
            Array(4) { Path(EDGE, INTAKE_Y, CYLINDER_X[it] - 14, INTAKE_Y, CYLINDER_X[it] - 14, VALVE_Y) },
            Array(4) { Path(CYLINDER_X[it] + 14, VALVE_Y, CYLINDER_X[it] + 14, EXHAUST_Y, EDGE, EXHAUST_Y) },
            Array(4) {
                val into = CYLINDER_X[(it + 2) % 4] - 14
                Path(CYLINDER_X[it] + 14, VALVE_Y, CYLINDER_X[it] + 14, EXHAUST_Y, EGR_X, EXHAUST_Y, EGR_X, INTAKE_Y, into, INTAKE_Y, into, VALVE_Y)
            },
        )
    }
}
