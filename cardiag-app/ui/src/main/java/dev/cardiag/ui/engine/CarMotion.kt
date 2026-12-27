package dev.cardiag.ui.engine

import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RUNNING_RPM
import kotlin.math.abs
import kotlin.math.exp

/** Turns what the car says into how the see-through car stands: pedals and lever go where they are, eased, and the road goes by at the car's speed. */
internal class CarMotion {
    val pose = CarPose()

    /** Pedals and lever have arrived. */
    var settled = true
        private set

    /** For how long the gear shown has not been told. */
    private var untold = 0f

    /**
     * One frame of [dt] seconds. [moves] is false while the drive is paused: then nothing turns, but a pedal on its way
     * arrives. [jumped] says that this moment does not follow the last one, and [still] that animations are off:
     * everything is then at once where it belongs.
     */
    fun step(dt: Float, s: LiveSnapshot, still: Boolean = false, jumped: Boolean = false, moves: Boolean = true) {
        val atOnce = still || jumped
        settled = true
        val pedals = if (atOnce) 1f else 1 - exp(-dt * PEDALS)
        pose.pedal = eased(pose.pedal, s.pedal ?: 0f, pedals)
        pose.clutch = eased(pose.clutch, if (s.clutch == true) 1f else 0f, pedals)
        pose.brake = eased(pose.brake, if (s.brake == true) 1f else 0f, pedals)

        if (s.gear != null || s.clutch != false || atOnce) { pose.gear = s.gear; untold = 0f }
        else if (moves) { untold += dt; if (untold >= HELD_SECONDS) pose.gear = null }
        val lever = if (atOnce) 1f else 1 - exp(-dt * LEVER)
        val gear = pose.gear ?: 0
        pose.leverX = eased(pose.leverX, if (gear == 0) 0f else ((gear - 1) / 2 - 1).toFloat(), lever)
        pose.leverY = eased(pose.leverY, if (gear == 0) 0f else if (gear % 2 == 1) 1f else -1f, lever)

        pose.running = (s.engine ?: 0f) > RUNNING_RPM
        pose.load = s.effort?.let { ((it - .1f) / .7f).coerceIn(0f, 1f) }
        if (still || !moves) return
        val metres = dt * (s.speed ?: 0f) / 3.6
        pose.road += metres
        pose.wheel += metres / WHEEL
    }

    private fun eased(from: Float, to: Float, part: Float): Float {
        val now = from + (to - from) * part
        if (abs(to - now) < .002f) return to
        settled = false
        return now
    }

    private companion object {
        const val PEDALS = 14f
        const val LEVER = 8f
        /** The gear cannot be told for a moment, between two readings or as the clutch takes hold: it is still the same one. */
        const val HELD_SECONDS = 1f
        /** A wheel's radius, in metres. */
        const val WHEEL = .3
    }
}
