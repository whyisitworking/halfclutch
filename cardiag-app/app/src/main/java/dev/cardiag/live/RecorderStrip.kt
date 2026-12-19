package dev.cardiag.live

import kotlin.math.sqrt

/**
 * The marks on the recorder paper: one row for each message type. One tick stands for six messages,
 * which is what "six times slower" means on paper that moves in real time. A tick is taller when
 * more of the message changed. Written by the board's thread, read by the drawing.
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
        var messages = 0L
        var mostChanged = 0
    }

    private val rows = Array(ids.size) { Row() }
    private val rowOf = IntArray(0x800) { id -> ids.indexOf(id) }

    @Synchronized fun onFrame(id: Int, changedBits: Int, tMs: Long) {
        if (id !in rowOf.indices) return
        val row = rows.getOrNull(rowOf[id]) ?: return
        if (changedBits > row.mostChanged) row.mostChanged = changedBits
        // the first message shows at once, then one tick closes each group of six
        if (row.messages % MESSAGES_PER_TICK == 0L) {
            val i = (row.written++ % KEPT).toInt()
            row.tMs[i] = tMs
            row.height[i] = height(row.mostChanged)
            row.mostChanged = 0
        } else {
            val i = ((row.written - 1) % KEPT).toInt()
            row.height[i] = maxOf(row.height[i], height(row.mostChanged))
            if (row.messages % MESSAGES_PER_TICK == MESSAGES_PER_TICK - 1L) row.mostChanged = 0
        }
        row.messages++
    }

    @Synchronized fun clear() = rows.forEach { it.written = 0; it.messages = 0; it.mostChanged = 0 }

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
        const val MESSAGES_PER_TICK = 6
        /** Ticks remembered for each row: more than fit on the paper, even at twice the car's message rate. */
        const val KEPT = 256
    }
}
