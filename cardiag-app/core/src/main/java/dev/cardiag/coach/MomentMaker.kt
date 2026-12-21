package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarCheck
import dev.cardiag.car.CarProfile
import dev.cardiag.car.Decoder
import dev.cardiag.live.effort

/**
 * Keeps the newest value of each signal and hands out one [Moment] per engine-speed message. Like
 * the live screen, it reads nothing until the car is known to be the one in the profile, and a
 * value not heard for a second is dropped. [now] gives the time of the message being heard.
 */
class MomentMaker(
    profile: CarProfile,
    private val motion: Motion,
    private val out: (Moment) -> Unit,
    private val now: () -> Long,
) : BoardListener {
    private class Value(private val decoder: Decoder?) {
        val id = decoder?.id ?: -1
        private var value = Float.NaN
        private var at = 0L

        fun hear(data: ByteArray, length: Int, tMs: Long) {
            value = decoder?.read(data, length) ?: return
            at = tMs
        }

        fun forget() { value = Float.NaN }

        fun fresh(tMs: Long): Float? = if (value.isNaN() || tMs - at > STALE_MS) null else value
    }

    private val check = CarCheck(profile)
    private val engine = Value(profile.engineSpeed)
    private val speed = Value(profile.roadSpeed)
    private val torque = Value(profile.torque)
    private val coolant = Value(profile.coolant)
    private val pedal = Value(profile.pedal)
    private val clutch = Value(profile.clutch)
    private val brake = Value(profile.brake)
    private val values = listOf(engine, speed, torque, coolant, pedal, clutch, brake)
    private var lastAt = 0L

    /** Whether the car is the one in the profile; null until it is clear. */
    val known: Boolean? get() = check.known

    override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        val t = now()
        // the adapter may have been moved to another car meanwhile
        if (t - lastAt > MOVED_MS) { check.reset(); values.forEach { it.forget() } }
        lastAt = t
        val wasKnown = check.known
        check.hear(id, t)
        if (check.known != true) {
            if (wasKnown == true) values.forEach { it.forget() }
            return
        }
        for (v in values) if (v.id == id) v.hear(data, length, t)
        if (id != engine.id) return
        val rpm = engine.fresh(t)
        out(Moment(
            tMs = t,
            rpm = rpm,
            kmh = speed.fresh(t),
            effort = rpm?.let { r -> torque.fresh(t)?.let { effort(it, r) } },
            pedal = pedal.fresh(t),
            coolant = coolant.fresh(t),
            clutch = clutch.fresh(t)?.let { it > 0f },
            brake = brake.fresh(t)?.let { it > 0f },
            turning = motion.turning(t),
            jolt = motion.jolt(t),
        ))
    }

    override fun onReply(text: String) = Unit
    override fun onRefused() = Unit
    override fun onDamaged() = Unit

    private companion object {
        const val STALE_MS = 1_000L
        const val MOVED_MS = 2_000L
    }
}
