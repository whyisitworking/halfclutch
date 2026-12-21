package dev.cardiag.live

import dev.cardiag.car.CarCheck
import dev.cardiag.car.Decoder

/**
 * The newest value of one signal, and perhaps the ones before it ([keepMs] of them, for a past
 * drive), beside the decoder that reads it. A value not heard for a second is dropped.
 */
internal class Signal(private val decoder: Decoder?, keepMs: Long = 0) {
    val id = decoder?.id ?: -1
    var now = Float.NaN
        private set
    private var at = 0L
    private val earlier = if (keepMs > 0) TimedRing((keepMs / EARLIER_EVERY_MS).toInt() + 2, columns = 1) else null

    fun hear(data: ByteArray, length: Int, tMs: Long) {
        now = decoder?.read(data, length) ?: return
        at = tMs
        earlier?.run { if (tMs - (newest ?: -EARLIER_EVERY_MS) >= EARLIER_EVERY_MS) { add(tMs); set(0, size - 1, now) } }
    }

    fun forget() { now = Float.NaN; earlier?.clear() }

    /** Null if it was unknown then, or had not been heard for a while. */
    fun fresh(tMs: Long): Float? {
        if (now.isNaN()) return null
        if (tMs >= at) return if (tMs - at > STALE_MS) null else now
        return earlier?.around(tMs, STALE_MS)
    }

    private companion object {
        const val STALE_MS = 1_000L
        const val EARLIER_EVERY_MS = 50L
    }
}

/**
 * Wraps a [CarCheck] for the one that hears every message: it starts over when the adapter has been
 * silent for [MOVED_MS] (it may be in another car now), and says when the car stopped being the right one.
 */
internal class KnownCar(val check: CarCheck) {
    @Volatile private var lastAt = 0L

    /** Set by [hear]: the adapter was silent so long that it may have been moved. */
    var moved = false
        private set

    /** Set by [hear]: the car was the right one, and no longer is. */
    var lost = false
        private set

    /** Feeds one message; true if the car is the one in the profile. */
    fun hear(id: Int, tMs: Long): Boolean {
        moved = tMs - lastAt > MOVED_MS
        if (moved) check.reset()
        lastAt = tMs
        val wasKnown = check.known
        check.hear(id, tMs)
        lost = wasKnown == true && check.known != true
        return check.known == true
    }

    /** The time of the last message. */
    val lastFrameAt get() = lastAt

    private companion object {
        const val MOVED_MS = 2_000L
    }
}
