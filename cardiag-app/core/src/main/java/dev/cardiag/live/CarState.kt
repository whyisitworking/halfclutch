package dev.cardiag.live

import dev.cardiag.car.CarCheck
import dev.cardiag.car.CarProfile

/**
 * What the car said at one engine-speed message. Null means not known: never heard, too old, or the car is not yet
 * known to be the one in the profile. [effort] is 0..1.
 */
data class CarMoment(
    val tMs: Long,
    val rpm: Float?,
    val kmh: Float?,
    val effort: Float?,
    val pedal: Float?,
    val coolant: Float?,
    val clutch: Boolean?,
    val brake: Boolean?,
)

/** Hears the car message by message, through whoever feeds a [CarState]. */
fun interface CarListener {
    /**
     * One message came at [tMs]. [known] says whether the car is the one in the profile, null until it is clear.
     * [moment] is the car's values, at each engine-speed message once the car is known; null otherwise.
     */
    fun heard(tMs: Long, known: Boolean?, moment: CarMoment?)
}

/**
 * The car as its messages tell it: whether it is the one in the profile, and the newest value of each signal the
 * screens and the coach read. For a past drive it also keeps the values of the last [keepMs] of the four a past moment
 * is asked for (engine, speed, torque, coolant); pedal, clutch and brake keep only their newest. Nothing is read out of a message until the car is known. Its values are forgotten when the car stops
 * being the right one; after a long silence they are simply too old to be given. Not thread-safe: its owner feeds it
 * from one thread and guards any reading from others.
 */
internal class CarState(profile: CarProfile, keepMs: Long = 0, check: CarCheck = CarCheck(profile)) {
    private val car = KnownCar(check)
    val engine = Signal(profile.engineSpeed, keepMs)
    val speed = Signal(profile.roadSpeed, keepMs)
    val torque = Signal(profile.torque, keepMs)
    val coolant = Signal(profile.coolant, keepMs)
    val pedal = Signal(profile.pedal)
    val clutch = Signal(profile.clutch)
    val brake = Signal(profile.brake)
    private val values = arrayOf(engine, speed, torque, coolant, pedal, clutch, brake)

    /** Whether the car is the one in the profile; null until it is clear. */
    val known: Boolean? get() = car.check.known

    /** Set by [hear]: the car was the right one, and no longer is; its values were forgotten. */
    val lost get() = car.lost

    /** The time of the last message. */
    val lastFrameAt get() = car.lastFrameAt

    /** The car's broadcast ids once they are settled; null before. See [CarCheck.broadcastIds]. */
    fun broadcastIds(): Set<Int>? = car.check.broadcastIds()

    /** Feeds one message heard at [tMs]; true if the car is the one in the profile. */
    fun hear(id: Int, data: ByteArray, length: Int, tMs: Long): Boolean {
        val isCar = car.hear(id, tMs)
        if (car.lost) forget()
        if (isCar) for (i in values.indices) { val v = values[i]; if (v.id == id) v.hear(data, length, tMs) }
        return isCar
    }

    /**
     * As [hear], and the one way from a message to a [CarMoment]: the moment at [tMs] if the car is known and [id] is
     * its engine speed's; null otherwise. Read [known] after it.
     */
    fun heard(id: Int, data: ByteArray, length: Int, tMs: Long): CarMoment? =
        if (hear(id, data, length, tMs) && id == engine.id) moment(tMs) else null

    /** The values at [tMs]. */
    fun moment(tMs: Long): CarMoment {
        val rpm = engine.fresh(tMs)
        return CarMoment(
            tMs = tMs,
            rpm = rpm,
            kmh = speed.fresh(tMs),
            effort = rpm?.let { r -> torque.fresh(tMs)?.let { effort(it, r) } },
            pedal = pedal.fresh(tMs),
            coolant = coolant.fresh(tMs),
            clutch = clutch.fresh(tMs)?.let { it > 0f },
            brake = brake.fresh(tMs)?.let { it > 0f },
        )
    }

    fun forget() { for (v in values) v.forget() }

    /** Starts over: the car is not yet known, and nothing is remembered. */
    fun reset() {
        car.check.reset()
        forget()
    }
}
