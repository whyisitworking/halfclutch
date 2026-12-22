package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import dev.cardiag.live.CarState

/** Feeds a [CarState] with every message, and tells [listener] of each, as the recorder does for the coach. */
class CarFeed(profile: CarProfile, private val listener: CarListener, private val now: () -> Long) : BoardListener {
    private val car = CarState(profile)

    override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        val t = now()
        val isCar = car.hear(id, data, length, t)
        listener.heard(t, car.known, if (isCar && id == car.engine.id) car.moment(t) else null)
    }

    override fun onReply(text: String) = Unit
    override fun onRefused() = Unit
    override fun onDamaged() = Unit
}

/** Makes the coach's moments from what the car said and the phone's [motion], as the coach does, and gives each to [out]. */
fun moments(motion: Motion, out: (Moment) -> Unit) = object : CarListener {
    private val reading = Motion.Reading()
    override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) {
        val c = moment ?: return
        motion.read(c.tMs, reading)
        out(Moment(c.tMs, c.rpm, c.kmh, c.effort, c.pedal, c.coolant, c.clutch, c.brake, reading.turning, reading.jolt))
    }
}
