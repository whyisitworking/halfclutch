package dev.cardiag.live

/** Everything the screen shows at one moment. Null means "not known", never zero. */
class LiveSnapshot(
    val frames: Long,
    val framesPerSecond: Int,
    val types: Int,
    val errors: Int,
    val engineRpm: Float?,
    val load: Float?,
    val egr: Float?,
    val railBar: Int?,
    val coolantC: Int?,
    /** [engineRpm] comes from a byte whose meaning is only likely: it may move the drawing, never be printed. */
    val likelySpeed: Boolean,
) {
    companion object {
        val Empty = LiveSnapshot(0, 0, 0, 0, null, null, null, null, null, likelySpeed = true)
    }
}
