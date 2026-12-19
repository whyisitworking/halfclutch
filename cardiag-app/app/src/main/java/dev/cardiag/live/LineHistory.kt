package dev.cardiag.live

/** The last seconds of engine speed and load. Written by the board's thread, read by the drawing. */
class LineHistory(private val capacity: Int = 512) {
    /** A reusable copy of part of the history, oldest first. Unknown load is NaN. */
    class Window(capacity: Int = 512) {
        val tMs = LongArray(capacity)
        val rpm = FloatArray(capacity)
        val load = FloatArray(capacity)
        var count = 0
            internal set

        /** No value has come for a while: the line must not go on as if one had. */
        fun stale(nowMs: Long) = count == 0 || nowMs - tMs[count - 1] > STALE_MS
    }

    private val tMs = LongArray(capacity)
    private val rpm = FloatArray(capacity)
    private val load = FloatArray(capacity)
    private var written = 0L

    @Synchronized fun add(tMs: Long, rpm: Float, load: Float?) {
        if (written > 0 && tMs - this.tMs[((written - 1) % capacity).toInt()] < EVERY_MS) return
        val i = (written++ % capacity).toInt()
        this.tMs[i] = tMs
        this.rpm[i] = rpm
        this.load[i] = load ?: Float.NaN
    }

    @Synchronized fun clear() { written = 0 }

    /** Copies everything from [fromMs] on, plus one point before it so a line reaches the edge. */
    @Synchronized fun read(fromMs: Long, into: Window) {
        val kept = minOf(written, capacity.toLong(), into.tMs.size.toLong()).toInt()
        var first = kept
        while (first > 0 && tMs[index(kept, first - 1)] >= fromMs) first--
        if (first > 0) first--
        into.count = kept - first
        for (k in 0 until into.count) {
            val i = index(kept, first + k)
            into.tMs[k] = tMs[i]
            into.rpm[k] = rpm[i]
            into.load[k] = load[i]
        }
    }

    private fun index(kept: Int, k: Int) = ((written - kept + k) % capacity).toInt()

    private companion object {
        const val EVERY_MS = 20
        const val STALE_MS = 300
    }
}
