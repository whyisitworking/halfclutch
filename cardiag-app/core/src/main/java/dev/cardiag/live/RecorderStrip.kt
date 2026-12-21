package dev.cardiag.live

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The broadcast rows of the Scan screen's paper (D49; the recorder paper D41 took off, brought back): one row for each
 * type of message the car sends by itself. A tick stands for six messages and is taller when more of them changed.
 * Ticks are never crowded closer than [CLOSEST_MS], however busy the car is, because more lines than that flicker. It
 * holds the last seconds of a live car. Every type is remembered; [ids] says which are shown, the fastest first. Written
 * by the board reader, read by the drawing once a frame.
 */
class RecorderStrip internal constructor(private val capacity: Int = KEPT) {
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
        /** Messages since the row was first heard, and when that was: how often it comes. */
        var count = 0
        var firstAt = 0L
    }

    private val rows = arrayOfNulls<Row>(0x800)

    /** The types on the paper, from the top down: the most often sent first, then by number; at most [MOST_ROWS]. */
    @Volatile var ids: List<Int> = emptyList()
        private set
    private val heardIds = ArrayList<Int>()
    private var orderedAt = 0L

    @Synchronized internal fun onFrame(id: Int, changedBits: Int, tMs: Long) {
        if (id !in rows.indices) return
        val row = rows[id] ?: Row(capacity).also { rows[id] = it; it.firstAt = tMs; heardIds += id; order(tMs) }
        if (tMs - orderedAt >= ORDER_EVERY_MS) order(tMs)
        val ticks = row.ticks
        row.count++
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

    /** As the approved picture orders them: by how often they come, and within that by number. */
    private fun order(tMs: Long) {
        orderedAt = tMs
        // a row heard once or not yet has no rate: it comes after every row that has one
        fun every(id: Int) = rows[id]!!.let { if (it.count < 2) Double.MAX_VALUE else (tMs - it.firstAt + 1).toDouble() / it.count }
        ids = heardIds.sortedBy(::every).take(MOST_ROWS)
            .sortedWith(compareBy({ id -> PERIODS_MS.count { every(id) > it } }, { it }))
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
    @Synchronized fun heard(id: Int, atMs: Long = Long.MAX_VALUE) = (rows[id]?.ticks?.upTo(atMs) ?: 0) > 0

    /** Sent so seldom, at that moment, that its ticks need to be heavier to be seen. */
    @Synchronized fun rare(id: Int, atMs: Long = Long.MAX_VALUE): Boolean {
        val ticks = rows[id]?.ticks ?: return false
        val newest = ticks.upTo(atMs) - 1
        return newest > 0 && ticks.time(newest) - ticks.time(newest - 1) >= RARE_MS
    }

    @Synchronized internal fun clear() {
        rows.fill(null)
        heardIds.clear()
        ids = emptyList()
    }

    /** Copies the ticks between two moments, oldest first. */
    @Synchronized fun read(id: Int, fromMs: Long, into: Ticks, untilMs: Long = Long.MAX_VALUE) {
        into.count = 0
        val ticks = rows[id]?.ticks ?: return
        val end = ticks.upTo(untilMs)
        val first = maxOf(ticks.before(fromMs), end - into.tMs.size)
        into.count = maxOf(end - first, 0)
        for (k in 0 until into.count) {
            into.tMs[k] = ticks.time(first + k)
            into.height[k] = ticks.value(0, first + k)
        }
    }

    /** D49: from 0.3 of the row, nothing changed, to 0.85, a third or more of the bits. */
    private fun height(bits: Int) = .3f + .55f * minOf(1f, sqrt(bits / 24f))

    companion object {
        private const val MESSAGES_PER_TICK = 6
        private const val CLOSEST_MS = 60L
        private const val SLACK_MS = 15
        /** Six messages sent every 100 ms or slower (D49), less a little for messages that come early. */
        private const val RARE_MS = 6 * 100 - 6 * SLACK_MS
        private const val ORDER_EVERY_MS = 1_000L
        private val PERIODS_MS = listOf(15, 35, 75, 150, 350, 750)

        /** As many as the approved picture has; more would be too small to read. */
        const val MOST_ROWS = 17

        /** Ticks remembered for each row: more than fit on the paper, even at twice the car's message rate. */
        const val KEPT = 256
    }
}
