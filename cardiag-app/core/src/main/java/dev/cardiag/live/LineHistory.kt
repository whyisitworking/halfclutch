package dev.cardiag.live

/**
 * Engine speed and load over time: the last seconds of a live car, or the whole of a past drive.
 * Written by one thread, read by the drawing.
 */
class LineHistory internal constructor(capacity: Int = POINTS) {
    /** A reusable copy of part of the history, oldest first. Unknown load is NaN. */
    /** Room for about 32 seconds: more than the small window's 30 shows. */
    class Window(capacity: Int = POINTS) {
        val tMs = LongArray(capacity)
        val rpm = FloatArray(capacity)
        val load = FloatArray(capacity)
        var count = 0
            internal set

        /** No value has come for a while: the line must not go on as if one had. */
        fun stale(nowMs: Long) = count == 0 || nowMs - tMs[count - 1] > STALE_MS

        /** Nothing is known of the time between this point and the next. */
        fun gapAfter(point: Int) = point + 1 < count && tMs[point + 1] - tMs[point] > STALE_MS
    }

    private val points = TimedRing(capacity, columns = 2)

    @Synchronized internal fun add(tMs: Long, rpm: Float, load: Float?) {
        points.newest?.let { if (tMs - it < EVERY_MS) return }
        points.add(tMs)
        points.set(RPM, points.size - 1, rpm)
        points.set(LOAD, points.size - 1, load ?: Float.NaN)
    }

    @Synchronized internal fun clear() = points.clear()

    /** Copies what lies between two moments, plus one point before it so a line reaches the edge. */
    @Synchronized fun read(fromMs: Long, into: Window, untilMs: Long = Long.MAX_VALUE) {
        val end = points.upTo(untilMs)
        val first = maxOf(points.before(fromMs) - 1, end - into.tMs.size, 0)
        into.count = maxOf(end - first, 0)
        for (k in 0 until into.count) {
            into.tMs[k] = points.time(first + k)
            into.rpm[k] = points.value(RPM, first + k)
            into.load[k] = points.value(LOAD, first + k)
        }
    }

    internal companion object {
        private const val RPM = 0
        private const val LOAD = 1
        private const val EVERY_MS = 20
        private const val STALE_MS = 300
        /** At most one point every [EVERY_MS], so about 32 seconds. */
        const val POINTS = 1600

        /** One that forgets nothing for [lengthMs]. */
        fun whole(lengthMs: Long) = LineHistory((lengthMs / EVERY_MS).toInt() + 2)
    }
}
