package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.live.CarListener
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
