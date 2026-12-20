package dev.cardiag.live

import kotlin.math.abs

/**
 * Values with their times, oldest first. It grows until it holds [most] entries; after that each new
 * one takes the place of the oldest. Times never go backwards. Not thread-safe.
 */
internal class TimedRing(private val most: Int, columns: Int) {
    private var times = LongArray(minOf(most, 256))
    private val values = Array(columns) { FloatArray(times.size) }
    private var written = 0L

    val size get() = minOf(written, times.size.toLong()).toInt()

    /** The newest time, or null while there is none. */
    val newest: Long? get() = if (written == 0L) null else time(size - 1)

    fun add(tMs: Long) {
        if (written == times.size.toLong() && times.size < most) {
            val room = minOf(times.size * 2L, most.toLong()).toInt()
            times = times.copyOf(room)
            for (c in values.indices) values[c] = values[c].copyOf(room)
        }
        times[(written++ % times.size).toInt()] = tMs
    }

    fun time(entry: Int) = times[slot(entry)]
    fun value(column: Int, entry: Int) = values[column][slot(entry)]
    fun set(column: Int, entry: Int, value: Float) { values[column][slot(entry)] = value }
    fun clear() { written = 0 }

    /** How many entries are older than [tMs]. */
    fun before(tMs: Long): Int {
        var low = 0
        var high = size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (time(middle) < tMs) low = middle + 1 else high = middle
        }
        return low
    }

    /** How many entries are as old as [tMs] or older. */
    fun upTo(tMs: Long) = if (tMs == Long.MAX_VALUE) size else before(tMs + 1)

    /** The value at [tMs], at most [staleMs] old. Just before the very first one, that one is the best there is. */
    fun around(tMs: Long, staleMs: Long): Float? {
        if (size == 0) return null
        val entry = maxOf(upTo(tMs) - 1, 0)
        return if (abs(tMs - time(entry)) > staleMs) null else value(0, entry)
    }

    private fun slot(entry: Int) = ((written - size + entry) % times.size).toInt()
}
