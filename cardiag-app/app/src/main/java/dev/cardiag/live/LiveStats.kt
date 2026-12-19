package dev.cardiag.live

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardSession
import dev.cardiag.car.CarProfile
import dev.cardiag.ui.RecorderStrip
import dev.cardiag.ui.engine.LineHistory

/**
 * Counts the car's messages and keeps the newest values. Written by the board's thread; the screen
 * takes one [snapshot] per drawn frame and never hears of single messages.
 */
class LiveStats(
    private val profile: CarProfile,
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
    private var rpm = Float.NaN
    private var rpmAt = 0L
    private var demo: DemoDrive? = null
    private var demoAt = 0L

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
        val trip = demo
        if (trip != null) {
            if (frames % 16 == 0L) trip.at((t - demoAt) / 1000f).let { history.add(t, it.engineRpm ?: 0f, it.load) }
            return
        }
        profile.engineSpeed(id, data, length)?.let {
            rpm = it
            rpmAt = t
            history.add(t, it, null)
        }
    }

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
        demo?.at((tMs - demoAt) / 1000f)?.let { return LiveSnapshot(frames, rate, types, errors, it.engineRpm, it.load, it.egr, it.railBar, it.coolantC, likelySpeed = false) }
        return LiveSnapshot(
            frames, rate, types, errors,
            engineRpm = if (rpm.isNaN() || tMs - rpmAt > STALE_MS) null else rpm,
            load = null, egr = null, railBar = null, coolantC = null,
            likelySpeed = profile.speedIsLikely,
        )
    }

    /** From now on the values come from the made-up trip, over replayed messages. Null ends it. */
    @Synchronized fun playDemo(trip: DemoDrive?, atMs: Long) {
        demo = trip
        demoAt = atMs
    }

    @Synchronized fun reset() {
        seen.fill(false); strangers.clear(); buckets.fill(0); bucketOf.fill(-1)
        frames = 0; types = 0; errors = 0; rpm = Float.NaN
        strip.clear(); history.clear()
    }

    private companion object {
        const val BUCKET_MS = 100L
        const val BUCKETS = 12
        const val STALE_MS = 1_000L
    }
}
