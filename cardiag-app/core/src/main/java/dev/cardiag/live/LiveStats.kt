package dev.cardiag.live

import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardSession
import dev.cardiag.car.CarCheck
import dev.cardiag.car.CarProfile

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
    check: CarCheck = CarCheck(profile),
) : BoardListener {
    private val car = CarState(profile, keepMs, check)
    private val engine = car.engine
    private val speed = car.speed
    private val torque = car.torque
    private val coolant = car.coolant
    /** How many messages came in each whole second of a past drive, kept where the next one begins. */
    private val seconds = if (keepMs > 0) TimedRing((keepMs / SECOND_MS).toInt() + 2, columns = 1) else null
    private var second = -1L
    private var inSecond = 0

    private val seen = BooleanArray(0x800)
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
    val lastFrameAt get() = car.lastFrameAt

    @Synchronized override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        val t = now()
        count(t)
        took(id, t, car.hear(id, data, length, t))
    }

    /**
     * As [onFrame], then tells [listener] what the car said ([CarState.heard]), after letting go of the lock, so that
     * its work never holds up a drawn frame. Null for messages nobody else may hear, such as the sample drive's.
     */
    fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int, listener: CarListener?) {
        if (listener == null) return onFrame(id, data, length, line, lineLength)
        val t: Long
        val known: Boolean?
        val moment: CarMoment?
        synchronized(this) {
            t = now()
            count(t)
            moment = car.heard(id, data, length, t)
            known = car.known
            took(id, t, known == true)
        }
        listener.heard(t, known, moment)
    }

    /** Counts a message of a past drive in its second. */
    private fun count(t: Long) {
        seconds?.run {
            if (t / SECOND_MS != second) {
                if (second >= 0) { add(t); set(0, size - 1, inSecond.toFloat()) }
                second = t / SECOND_MS
                inSecond = 0
            }
            inSecond++
        }
    }

    /** What is kept beside the car's values, once the car has heard the message: [known] if it is the car in the profile. */
    private fun took(id: Int, t: Long, known: Boolean) {
        if (car.lost) forgetLine()
        val bucket = t / BUCKET_MS
        val slot = (bucket % BUCKETS).toInt()
        if (bucketOf[slot] != bucket) { bucketOf[slot] = bucket; buckets[slot] = 0 }
        buckets[slot]++
        if (id !in seen.indices) {
            if (strangers.add(id)) types++
            return
        }
        if (!seen[id]) { seen[id] = true; types++ }
        if (!known) return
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
            car.known, seconds?.run { around(tMs, 2 * SECOND_MS)?.toInt() ?: 0 } ?: rate, types, errors,
            engine = rpm, speed = speed.fresh(tMs), effort = rpm?.let { torque.fresh(tMs)?.let { effort(it, rpm) } }, coolant = coolant.fresh(tMs),
        )
    }

    /** The car's broadcast ids once they are settled; null before. See [CarCheck.broadcastIds]. */
    @Synchronized fun broadcastIds(): Set<Int>? = car.broadcastIds()

    @Synchronized fun reset() {
        seen.fill(false); strangers.clear(); buckets.fill(0); bucketOf.fill(-1)
        types = 0; errors = 0
        car.reset()
        forgetLine()
    }

    /** What is kept beside the car's values, forgotten with them. */
    private fun forgetLine() {
        coldest = Float.NaN
        warmAtMs = null
        history.clear()
    }

    private companion object {
        const val BUCKET_MS = 100L
        const val BUCKETS = 12
        const val SECOND_MS = 1_000L
    }
}
