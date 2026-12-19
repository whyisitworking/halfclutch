package dev.cardiag.live

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The ticks on the recorder paper, one row for each type of message. A tick stands for six messages
 * and is taller when more of them changed. Ticks are never crowded closer than [CLOSEST_MS], however
 * busy the car is, because more lines than that flicker. Written by the board's thread, read by the
 * drawing.
 */
class RecorderStrip(val ids: List<Int>) {
    class Ticks(capacity: Int = KEPT) {
        val tMs = LongArray(capacity)
        val height = FloatArray(capacity)
        var count = 0
            internal set
    }

    private class Row {
        val tMs = LongArray(KEPT)
        val height = FloatArray(KEPT)
        var written = 0L
        /** Messages since the newest tick. */
        var messages = 0
        /** Where the newest tick stands, and how far apart they come. */
        var at = 0.0
        var every = 0.0
    }

    private val rows = Array(ids.size) { Row() }
    private val rowOf = IntArray(0x800) { id -> ids.indexOf(id) }

    @Synchronized fun onFrame(id: Int, changedBits: Int, tMs: Long) {
        if (id !in rowOf.indices) return
        val row = rows.getOrNull(rowOf[id]) ?: return
        row.messages++
        if (row.written > 0 && (row.messages < MESSAGES_PER_TICK || tMs - row.at < CLOSEST_MS - SLACK_MS)) {
            // belongs to the newest tick, which grows if more has changed
            val i = ((row.written - 1) % KEPT).toInt()
            row.height[i] = maxOf(row.height[i], height(changedBits))
            return
        }
        row.messages = 0
        row.at = evenly(row, tMs)
        val i = (row.written++ % KEPT).toInt()
        row.tMs[i] = Math.round(row.at)
        row.height[i] = height(changedBits)
    }

    /**
     * Messages reach the phone in bunches, a little early or late. A tick that comes about when the
     * rhythm so far says it should is put where the rhythm says, so the lines stand evenly.
     */
    private fun evenly(row: Row, tMs: Long): Double {
        if (row.written == 0L) return tMs.toDouble()
        val due = row.at + row.every
        val off = tMs - due
        if (row.every > 0 && abs(off) <= SLACK_MS) return maxOf(due + off / 16, row.at + CLOSEST_MS)
        row.every = maxOf(tMs - row.at, CLOSEST_MS.toDouble())
        return maxOf(tMs.toDouble(), row.at + CLOSEST_MS)
    }

    /** Whether the car has sent this type at all in this connection. */
    @Synchronized fun heard(row: Int) = rows[row].written > 0

    /** Sent so seldom that its ticks need to be heavier to be seen. */
    @Synchronized fun rare(row: Int) = rows[row].every >= RARE_MS

    @Synchronized fun clear() = rows.forEach { it.written = 0; it.messages = 0; it.every = 0.0 }

    @Synchronized fun read(row: Int, fromMs: Long, into: Ticks) {
        val r = rows[row]
        val kept = minOf(r.written, KEPT.toLong(), into.tMs.size.toLong()).toInt()
        into.count = 0
        for (k in 0 until kept) {
            val i = ((r.written - kept + k) % KEPT).toInt()
            if (r.tMs[i] < fromMs) continue
            into.tMs[into.count] = r.tMs[i]
            into.height[into.count++] = r.height[i]
        }
    }

    private fun height(bits: Int) = .28f + .67f * minOf(1f, sqrt(bits / 24f))

    companion object {
        private const val MESSAGES_PER_TICK = 6
        private const val CLOSEST_MS = 60L
        private const val SLACK_MS = 15
        private const val RARE_MS = 300

        /** Ticks remembered for each row: more than fit on the paper, even at twice the car's message rate. */
        const val KEPT = 256
    }
}
