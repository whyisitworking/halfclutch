package dev.cardiag.live

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardSession
import dev.cardiag.car.CarCheck
import dev.cardiag.car.CarProfile
import dev.cardiag.car.Decoder

/**
 * Counts the car's messages and keeps the newest values. Written by the thread that reads them; the
 * screen takes one [snapshot] per drawn frame and never hears of single messages. For a past drive
 * it also keeps the values of the last [keepMs], so that any moment can be asked for. Nothing is
 * read out of a message until [check] says that the car is the one in the profile.
 */
internal class LiveStats(
    private val profile: CarProfile,
    private val history: LineHistory,
    private val now: () -> Long,
    keepMs: Long = 0,
    private val check: CarCheck = CarCheck(profile),
    /** The broadcast rows of the Scan screen's paper, for a live car. */
    private val strip: RecorderStrip? = null,
) : BoardListener {
    /** The newest value of one signal, and perhaps the ones before it, beside the decoder that reads it. */
    private class Value(private val decoder: Decoder?, keepMs: Long) {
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
    }

    private val engine = Value(profile.engineSpeed, keepMs)
    private val speed = Value(profile.roadSpeed, keepMs)
    private val torque = Value(profile.torque, keepMs)
    private val coolant = Value(profile.coolant, keepMs)
    private val values = listOf(engine, speed, torque, coolant)
    /** How many messages came in each whole second of a past drive, kept where the next one begins. */
    private val seconds = if (keepMs > 0) TimedRing((keepMs / SECOND_MS).toInt() + 2, columns = 1) else null
    private var second = -1L
    private var inSecond = 0

    private val seen = BooleanArray(0x800)
    private val last = LongArray(0x800)
    private val strangers = HashSet<Int>()
    private val buckets = IntArray(BUCKETS)
    private val bucketOf = LongArray(BUCKETS) { -1 }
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
        // the adapter may have been moved to another car meanwhile
        if (t - lastFrameAt > MOVED_MS) check.reset()
        lastFrameAt = t
        seconds?.run {
            if (t / SECOND_MS != second) {
                if (second >= 0) { add(t); set(0, size - 1, inSecond.toFloat()) }
                second = t / SECOND_MS
                inSecond = 0
            }
            inSecond++
        }
        val wasKnown = check.known
        check.hear(id, t)
        val known = check.known == true
        if (wasKnown == true && !known) forgetValues()
        val bucket = t / BUCKET_MS
        val slot = (bucket % BUCKETS).toInt()
        if (bucketOf[slot] != bucket) { bucketOf[slot] = bucket; buckets[slot] = 0 }
        buckets[slot]++
        if (id !in seen.indices) {
            if (strangers.add(id)) types++
            return
        }
        if (strip != null && CarCheck.isBroadcast(id)) {
            var bits = 0L
            for (i in 0 until length) bits = (bits shl 8) or (data[i].toLong() and 0xFF)
            strip.onFrame(id, if (seen[id]) java.lang.Long.bitCount(bits xor last[id]) else 0, t)
            last[id] = bits
        }
        if (!seen[id]) { seen[id] = true; types++ }
        if (!known) return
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

    /** The moment [atMs], or now. The clock is read inside the lock, so no message can be newer than it. */
    @Synchronized fun snapshot(atMs: Long? = null): LiveSnapshot {
        val tMs = atMs ?: now()
        val current = tMs / BUCKET_MS
        var rate = 0
        // the ten whole tenths before this one, so the number does not sag while a tenth fills up
        for (i in 0 until BUCKETS) if (bucketOf[i] in current - 10 until current) rate += buckets[i]
        val rpm = engine.fresh(tMs)
        return LiveSnapshot(
            check.known, seconds?.run { around(tMs, 2 * SECOND_MS)?.toInt() ?: 0 } ?: rate, types, errors,
            engine = rpm, speed = speed.fresh(tMs), effort = rpm?.let { torque.fresh(tMs)?.let { effort(it, rpm) } }, coolant = coolant.fresh(tMs),
        )
    }

    /** The car's broadcast ids once they are settled; null before. See [CarCheck.broadcastIds]. */
    @Synchronized fun broadcastIds(): Set<Int>? = check.broadcastIds()

    @Synchronized fun reset() {
        seen.fill(false); strangers.clear(); buckets.fill(0); bucketOf.fill(-1)
        types = 0; errors = 0
        check.reset()
        strip?.clear()
        forgetValues()
    }

    private fun forgetValues() {
        values.forEach { it.forget() }
        coldest = Float.NaN
        warmAtMs = null
        history.clear()
    }

    private companion object {
        const val BUCKET_MS = 100L
        const val BUCKETS = 12
        const val STALE_MS = 1_000L
        const val EARLIER_EVERY_MS = 50L
        const val SECOND_MS = 1_000L
        const val MOVED_MS = 2_000L
    }
}
