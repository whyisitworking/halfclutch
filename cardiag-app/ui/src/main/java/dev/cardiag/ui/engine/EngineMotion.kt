package dev.cardiag.ui.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** How the drawn engine moves. Lengths are drawing units: the drawing is 390 wide. */
internal object EngineMotion {
    const val CRANK_Y = 296f
    const val THROW = 29f
    const val ROD = 118f
    const val HEAD = 124f
    const val VALVE_TRAVEL = 7f
    const val EXHAUST_OPENS = .25f
    const val INTAKE_OPENS = .5f

    /** How much of a frame's movement shows, as on a camera: moving parts blur, fast gas streaks. */
    const val SHUTTER = .85f

    /** A third of the real engine's speed, as the user chose after driving with a quarter. */
    const val SLOWED = 3f

    private val ORDER = intArrayOf(0, 3, 1, 2) // position of each cylinder in the firing order 1-3-4-2

    /** Where [cylinder] is in its four strokes: 0 ignition, .25 exhaust, .5 intake, .75 compression. */
    fun firing(crankTurns: Double, cylinder: Int): Float {
        val cycle = crankTurns / 2 - ORDER[cylinder] / 4.0
        return (cycle - floor(cycle)).toFloat().let { if (it >= 1f) 0f else it }
    }

    private fun angle(firing: Float) = firing * 2 * 2 * PI.toFloat()

    fun crankPinY(firing: Float): Float = CRANK_Y - THROW * cos(angle(firing))

    fun crankCos(firing: Float): Float = cos(angle(firing))

    fun crankSin(firing: Float): Float = sin(angle(firing))

    fun pistonPinY(firing: Float): Float {
        val side = THROW * sin(angle(firing))
        return crankPinY(firing) - sqrt(ROD * ROD - side * side)
    }

    fun crownY(firing: Float): Float = pistonPinY(firing) - 16f

    /** How far a valve that opens at [opensAt] is open, 0..1. It stays open for one stroke. */
    fun lift(firing: Float, opensAt: Float): Float =
        if (firing > opensAt && firing < opensAt + .25f) sin((firing - opensAt) * 4 * PI.toFloat()) else 0f

    /** How red the engine looks: 0 while idling, 1 from half effort. Set from the user's real drives. */
    fun heat(effort: Float): Float = smooth((effort - .08f) / .42f)

    fun smooth(x: Float): Float {
        val k = x.coerceIn(0f, 1f)
        return k * k * (3 - 2 * k)
    }
}

/** Heat as metal has it: it comes at once and goes slowly. */
internal class Glow {
    var heat = 0f
        private set

    fun step(dtSeconds: Float, towards: Float) {
        heat += (towards - heat) * (1 - exp(-dtSeconds * if (towards > heat) COMES else GOES))
        if (abs(towards - heat) < .0005f) heat = towards
    }

    private companion object {
        const val COMES = 14f
        const val GOES = 1.6f
    }
}
