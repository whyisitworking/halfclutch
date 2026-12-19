package dev.cardiag.live

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardSession
import dev.cardiag.car.CarProfile
import dev.cardiag.car.Decoder

/**
 * Counts the car's messages and keeps the newest values. Written by the board's thread; the screen
 * takes one [snapshot] per drawn frame and never hears of single messages.
 */
internal class LiveStats(
    private val profile: CarProfile,
    private val strip: RecorderStrip,
    private val history: LineHistory,
    private val now: () -> Long,
) : BoardListener {
    /** The newest value of one signal, beside the decoder that reads it. */
    private class Value(private val decoder: Decoder?) {
        val id = decoder?.id ?: -1
        var now = Float.NaN
            private set
        private var at = 0L

        fun hear(data: ByteArray, length: Int, tMs: Long) { decoder?.read(data, length)?.let { now = it; at = tMs } }
        fun forget() { now = Float.NaN }

        /** Null if it is unknown or has not been heard for a while. */
        fun fresh(tMs: Long): Float? = if (now.isNaN() || tMs - at > STALE_MS) null else now
    }

    private val engine = Value(profile.engineSpeed)
    private val speed = Value(profile.roadSpeed)
    private val torque = Value(profile.torque)
    private val coolant = Value(profile.coolant)
    private val values = listOf(engine, speed, torque, coolant)

    private val seen = BooleanArray(0x800)
    private val last = LongArray(0x800)
    private val strangers = HashSet<Int>()
    private val buckets = IntArray(BUCKETS)
    private val bucketOf = LongArray(BUCKETS) { -1 }
    private var frames = 0L
    private var types = 0
    private var errors = 0
    private var coldest = Float.NaN

    /** When the engine reached full warmth in this connection; null if it has not, or already was warm. */
    @Volatile var warmAtMs: Long? = null
        private set

    /** When the last message came. */
    @Volatile var lastFrameAt = 0L
        private set

    @Synchronized override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        val t = now()
        frames++
        lastFrameAt = t
        val bucket = t / BUCKET_MS
        val slot = (bucket % BUCKETS).toInt()
        if (bucketOf[slot] != bucket) { bucketOf[slot] = bucket; buckets[slot] = 0 }
        buckets[slot]++
        if (id !in seen.indices) {
            if (strangers.add(id)) types++
            return
        }
        var bits = 0L
        for (i in 0 until length) bits = (bits shl 8) or (data[i].toLong() and 0xFF)
        val changed = if (seen[id]) java.lang.Long.bitCount(bits xor last[id]) else 0
        if (!seen[id]) { seen[id] = true; types++ }
        last[id] = bits
        strip.onFrame(id, changed, t)
        for (v in values) if (v.id == id) v.hear(data, length, t)
        if (id == engine.id) history.add(t, engine.now, torque.fresh(t)?.let { effort(it, engine.now) })
        if (id == coolant.id) noticeWarmth(coolant.now, t)
    }

    private fun noticeWarmth(celsius: Float, tMs: Long) {
        if (coldest.isNaN() || celsius < coldest) coldest = celsius
        if (warmAtMs == null && coldest < profile.coldBelowCelsius && celsius >= profile.warmFromCelsius) warmAtMs = tMs
    }

    override fun onReply(text: String) = Unit

    @Synchronized override fun onRefused() { errors++ }

    @Synchronized override fun onDamaged() { errors++ }

    /** The board's answer to F. */
    @Synchronized fun onStatus(flags: Int) { if (flags and BoardSession.DROPPED != 0) errors++ }

    /** A message this app failed to store. */
    @Synchronized fun onLost() { errors++ }

    @Synchronized fun snapshot(tMs: Long): LiveSnapshot {
        val current = tMs / BUCKET_MS
        var rate = 0
        // the ten whole tenths before this one, so the number does not sag while a tenth fills up
        for (i in 0 until BUCKETS) if (bucketOf[i] in current - 10 until current) rate += buckets[i]
        val rpm = engine.fresh(tMs)
        return LiveSnapshot(
            frames, rate, types, errors,
            engine = rpm, speed = speed.fresh(tMs), effort = rpm?.let { torque.fresh(tMs)?.let { effort(it, rpm) } }, coolant = coolant.fresh(tMs),
        )
    }

    @Synchronized fun reset() {
        seen.fill(false); strangers.clear(); buckets.fill(0); bucketOf.fill(-1)
        frames = 0; types = 0; errors = 0
        values.forEach { it.forget() }
        coldest = Float.NaN
        warmAtMs = null
        strip.clear(); history.clear()
    }

    private companion object {
        const val BUCKET_MS = 100L
        const val BUCKETS = 12
        const val STALE_MS = 1_000L
    }
}
