package dev.cardiag.live

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The ticks on the recorder paper, one row for each type of message. A tick stands for six messages
 * and is taller when more of them changed. Ticks are never crowded closer than [CLOSEST_MS], however
 * busy the car is, because more lines than that flicker. It holds the last seconds of a live car, or
 * the whole of a past drive. Written by one thread, read by the drawing.
 */
class RecorderStrip internal constructor(val ids: List<Int>, capacity: Int = KEPT) {
    class Ticks(capacity: Int = KEPT) {
        val tMs = LongArray(capacity)
        val height = FloatArray(capacity)
        var count = 0
            internal set
    }

    private class Row(capacity: Int) {
        val ticks = TimedRing(capacity, columns = 1)
        /** Messages since the newest tick. */
        var messages = 0
        /** Where the newest tick stands, and how far apart they come. */
        var at = 0.0
        var every = 0.0
    }

    private val rows = Array(ids.size) { Row(capacity) }
    private val rowOf = IntArray(0x800) { id -> ids.indexOf(id) }

    @Synchronized internal fun onFrame(id: Int, changedBits: Int, tMs: Long) {
        if (id !in rowOf.indices) return
        val row = rows.getOrNull(rowOf[id]) ?: return
        val ticks = row.ticks
        row.messages++
        if (ticks.size > 0 && (row.messages < MESSAGES_PER_TICK || tMs - row.at < CLOSEST_MS - SLACK_MS)) {
            // belongs to the newest tick, which grows if more has changed
            val newest = ticks.size - 1
            ticks.set(0, newest, maxOf(ticks.value(0, newest), height(changedBits)))
            return
        }
        row.messages = 0
        row.at = evenly(row, tMs)
        ticks.add(Math.round(row.at))
        ticks.set(0, ticks.size - 1, height(changedBits))
    }

    /**
     * Messages reach the phone in bunches, a little early or late. A tick that comes about when the
     * rhythm so far says it should is put where the rhythm says, so the lines stand evenly.
     */
    private fun evenly(row: Row, tMs: Long): Double {
        if (row.ticks.size == 0) return tMs.toDouble()
        val due = row.at + row.every
        val off = tMs - due
        if (row.every > 0 && abs(off) <= SLACK_MS) return maxOf(due + off / 16, row.at + CLOSEST_MS)
        row.every = maxOf(tMs - row.at, CLOSEST_MS.toDouble())
        return maxOf(tMs.toDouble(), row.at + CLOSEST_MS)
    }

    /** Whether the car had sent this type at all by then. */
    @Synchronized fun heard(row: Int, atMs: Long = Long.MAX_VALUE) = rows[row].ticks.upTo(atMs) > 0

    /** Sent so seldom, at that moment, that its ticks need to be heavier to be seen. */
    @Synchronized fun rare(row: Int, atMs: Long = Long.MAX_VALUE): Boolean {
        val ticks = rows[row].ticks
        val newest = ticks.upTo(atMs) - 1
        return newest > 0 && ticks.time(newest) - ticks.time(newest - 1) >= RARE_MS
    }

    @Synchronized internal fun clear() = rows.forEach { it.ticks.clear(); it.messages = 0; it.every = 0.0 }

    /** Copies the ticks between two moments, oldest first. */
    @Synchronized fun read(row: Int, fromMs: Long, into: Ticks, untilMs: Long = Long.MAX_VALUE) {
        val ticks = rows[row].ticks
        val end = ticks.upTo(untilMs)
        val first = maxOf(ticks.before(fromMs), end - into.tMs.size)
        into.count = maxOf(end - first, 0)
        for (k in 0 until into.count) {
            into.tMs[k] = ticks.time(first + k)
            into.height[k] = ticks.value(0, first + k)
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

        /** One that forgets nothing for [lengthMs]. */
        internal fun whole(ids: List<Int>, lengthMs: Long) = RecorderStrip(ids, (lengthMs / CLOSEST_MS).toInt() + 2)
    }
}
