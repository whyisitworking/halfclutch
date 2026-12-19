package dev.cardiag.live

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardSession
import dev.cardiag.car.CarProfile
import dev.cardiag.car.Decoder

/**
 * Counts the car's messages and keeps the newest values. Written by the board's thread; the screen
 * takes one [snapshot] per drawn frame and never hears of single messages.
 */
class LiveStats(
    profile: CarProfile,
    private val strip: RecorderStrip,
    private val history: LineHistory,
    private val now: () -> Long,
) : BoardListener {
    private val seen = BooleanArray(0x800)
    private val last = LongArray(0x800)
    private val strangers = HashSet<Int>()
    private val buckets = IntArray(BUCKETS)
    private val bucketOf = LongArray(BUCKETS) { -1 }
    private var frames = 0L
    private var types = 0
    private var errors = 0
    /** The newest value of each signal, beside the decoder that reads it. */
    private class Value(val decoder: Decoder) { var now = Float.NaN; var at = 0L }

    private val values = profile.decoders.map { Value(it) }
    private val byId = values.groupBy { it.decoder.id }
    private val engine = value("engine_speed")
    private val speed = value("road_speed")
    private val torque = value("engine_torque")
    private val coolant = value("coolant")
    private var coldest = Float.NaN

    private fun value(key: String) = values.firstOrNull { it.decoder.key == key }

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
        val carried = byId[id] ?: return
        for (v in carried) v.decoder.read(data, length)?.let { v.now = it; v.at = t }
        if (engine?.decoder?.id == id) history.add(t, engine.now, fresh(torque, t)?.let { effort(it, engine.now) })
        if (coolant?.decoder?.id == id) noticeWarmth(coolant.now, t)
    }

    private fun noticeWarmth(celsius: Float, tMs: Long) {
        if (coldest.isNaN() || celsius < coldest) coldest = celsius
        if (warmAtMs == null && coldest < STILL_COLD && celsius >= WARM) warmAtMs = tMs
    }

    /** The value, unless it is unknown or has not been heard for a while. */
    private fun fresh(v: Value?, tMs: Long): Float? = if (v == null || v.now.isNaN() || tMs - v.at > STALE_MS) null else v.now

    private fun reading(v: Value?, tMs: Long) = fresh(v, tMs)?.let { Reading(it, v!!.decoder.likely) }

    override fun onReply(text: String) = Unit

    @Synchronized override fun onRefused() { errors++ }

    /** The board's answer to F. */
    @Synchronized fun onStatus(flags: Int) { if (flags and BoardSession.DROPPED != 0) errors++ }

    /** Messages this app failed to store. */
    @Synchronized fun onLost() { errors++ }

    @Synchronized fun snapshot(tMs: Long): LiveSnapshot {
        val current = tMs / BUCKET_MS
        var rate = 0
        // the ten whole tenths before this one, so the number does not sag while a tenth fills up
        for (i in 0 until BUCKETS) if (bucketOf[i] in current - 10 until current) rate += buckets[i]
        return LiveSnapshot(
            frames, rate, types, errors,
            engine = reading(engine, tMs), speed = reading(speed, tMs), effort = fresh(engine, tMs)?.let { rpm -> fresh(torque, tMs)?.let { Reading(effort(it, rpm), torque!!.decoder.likely) } }, coolant = reading(coolant, tMs),
            egr = null, // only the engine computer can say, once it may be asked
        )
    }

    @Synchronized fun reset() {
        seen.fill(false); strangers.clear(); buckets.fill(0); bucketOf.fill(-1)
        frames = 0; types = 0; errors = 0
        values.forEach { it.now = Float.NaN }
        coldest = Float.NaN
        warmAtMs = null
        strip.clear(); history.clear()
    }

    private companion object {
        const val BUCKET_MS = 100L
        const val BUCKETS = 12
        const val STALE_MS = 1_000L
        const val STILL_COLD = 75f
        const val WARM = 85f
    }
}
