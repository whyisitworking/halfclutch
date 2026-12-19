package dev.cardiag.ui.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** How the drawn engine moves. Lengths are drawing units: the drawing is 390 wide. */
object EngineMotion {
    const val CRANK_Y = 296f
    const val THROW = 29f
    const val ROD = 118f
    const val HEAD = 124f
    const val VALVE_TRAVEL = 7f
    const val EXHAUST_OPENS = .25f
    const val INTAKE_OPENS = .5f

    /** Shown this many times slower than the real engine, so the eye can follow it. */
    const val SLOWED = 22f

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

    /** How red the engine looks: 0 up to an easy cruise (38 % load), 1 from 88 %. */
    fun heat(load: Float): Float {
        val k = ((load - .38f) / .5f).coerceIn(0f, 1f)
        return k * k * (3 - 2 * k)
    }
}
