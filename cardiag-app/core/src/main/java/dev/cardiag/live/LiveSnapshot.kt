package dev.cardiag.live

/** A value read from the car. [likely] means its meaning has not been confirmed yet. */
class Reading(val value: Float, val likely: Boolean)

/** Everything the screen shows at one moment. Null means "not known", never zero. */
class LiveSnapshot(
    val frames: Long,
    val framesPerSecond: Int,
    val types: Int,
    val errors: Int,
    /** rpm */
    val engine: Reading?,
    /** km/h */
    val speed: Reading?,
    /** How hard the engine works, 0 to 1. */
    val effort: Reading?,
    /** °C */
    val coolant: Reading?,
    /** How far the EGR valve is open, 0 to 1. */
    val egr: Float?,
) {
    companion object {
        val Empty = LiveSnapshot(0, 0, 0, 0, null, null, null, null, null)
    }
}
