package dev.cardiag.live

/** Below this the engine is not running: the torque signal then means nothing. */
const val RUNNING_RPM = 40f

/** How hard the engine works, 0 to 1, from its torque in percent. */
internal fun effort(torquePercent: Float, rpm: Float) = if (rpm < RUNNING_RPM) 0f else torquePercent / 100

/** Everything the screen shows at one moment. Null means "not known", never zero. */
data class LiveSnapshot(
    /** Whether this is a car whose messages can be read. Null until it is clear. */
    val known: Boolean?,
    val framesPerSecond: Int,
    val types: Int,
    val errors: Int,
    /** rpm */
    val engine: Float?,
    /** km/h */
    val speed: Float?,
    /** How hard the engine works, 0 to 1. */
    val effort: Float?,
    /** °C */
    val coolant: Float?,
    /** How far the EGR valve is open, 0 to 1. Unknown until the app may ask the engine computer. */
    val egr: Float? = null,
    /** How far the accelerator is down, 0 to 1. */
    val pedal: Float? = null,
    /** Whether they are pressed; the car does not say how far. */
    val clutch: Boolean? = null,
    val brake: Boolean? = null,
    /** 0 is neutral. See [Gears]. */
    val gear: Int? = null,
) {
    /** Whether a car whose messages can be read stands still; null when that is not known. */
    internal val standsStill: Boolean? get() = if (known == true) speed?.let { it <= 0f } else null

    companion object {
        val Empty = LiveSnapshot(null, 0, 0, 0, null, null, null, null)
    }
}
