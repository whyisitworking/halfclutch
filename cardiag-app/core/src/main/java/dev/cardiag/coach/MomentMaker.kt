package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarCheck
import dev.cardiag.car.CarProfile
import dev.cardiag.live.KnownCar
import dev.cardiag.live.Signal
import dev.cardiag.live.effort

/**
 * Keeps the newest value of each signal and hands out one [Moment] per engine-speed message. Like
 * the live screen, it reads nothing until the car is known to be the one in the profile, and a
 * value not heard for a second is dropped. [now] gives the time of the message being heard.
 *
 * The coach no longer uses it: it hears a [dev.cardiag.live.CarState]. It stays as the reference that
 * CarStateTest compares with, message for message, until the recorder feeds the coach (M3 B's last step).
 */
class MomentMaker(
    profile: CarProfile,
    private val motion: Motion,
    private val out: (Moment) -> Unit,
    private val now: () -> Long,
) : BoardListener {
    private val car = KnownCar(CarCheck(profile))
    private val engine = Signal(profile.engineSpeed)
    private val speed = Signal(profile.roadSpeed)
    private val torque = Signal(profile.torque)
    private val coolant = Signal(profile.coolant)
    private val pedal = Signal(profile.pedal)
    private val clutch = Signal(profile.clutch)
    private val brake = Signal(profile.brake)
    private val values = arrayOf(engine, speed, torque, coolant, pedal, clutch, brake)
    private val reading = Motion.Reading()

    /** False when nobody uses the moments: the car is still checked, and nothing is read out of it. */
    var decoding = false

    /** Whether the car is the one in the profile; null until it is clear. */
    val known: Boolean? get() = car.check.known

    override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        val t = now()
        val isCar = car.hear(id, t)
        // the adapter may have been moved to another car, or this one is not the car after all
        if (car.moved || car.lost) for (i in values.indices) values[i].forget()
        if (!isCar || !decoding) return
        for (i in values.indices) { val v = values[i]; if (v.id == id) v.hear(data, length, t) }
        if (id != engine.id) return
        val rpm = engine.fresh(t)
        motion.read(t, reading)
        out(Moment(
            tMs = t,
            rpm = rpm,
            kmh = speed.fresh(t),
            effort = rpm?.let { r -> torque.fresh(t)?.let { effort(it, r) } },
            pedal = pedal.fresh(t),
            coolant = coolant.fresh(t),
            clutch = clutch.fresh(t)?.let { it > 0f },
            brake = brake.fresh(t)?.let { it > 0f },
            turning = reading.turning,
            jolt = reading.jolt,
        ))
    }

    override fun onReply(text: String) = Unit
    override fun onRefused() = Unit
    override fun onDamaged() = Unit
}
