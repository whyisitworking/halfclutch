package dev.cardiag.live

/**
 * The asked rows of the Scan screen's paper (D49): one row for each module found, and one for the first check or the
 * sweep while it runs. Each row has a tick for every [BUCKET_MS] of paper in which something was asked of it, never
 * closer (D36's minimum): [ANSWERED] if any question in it was answered, as long as its longest reply; else [REFUSED]
 * if any was refused; else [NO_REPLY]. Written by the board reader as questions are answered; the drawing reads [rows],
 * [asking] and the ticks once a frame, and never hears of a single question.
 */
class AskedStrip internal constructor(private val capacity: Int = KEPT) {
    /** One row: [label] in bold (the module's request id), [line] under it (what it is being asked, e.g. `Mode 21`). */
    data class Row(val key: Int, val label: String, val line: String)

    class Ticks(capacity: Int = KEPT) {
        val tMs = LongArray(capacity)
        /** [ANSWERED], [REFUSED] or [NO_REPLY]. */
        val kind = IntArray(capacity)
        /** The longest reply in the tick, for an answered one. */
        val bytes = IntArray(capacity)
        var count = 0
            internal set
    }

    /** The rows on the paper, from the top down. */
    @Volatile var rows: List<Row> = emptyList()
        private set

    /** The key of the row being asked, or null while the phone is not asking. */
    @Volatile var asking: Int? = null
        private set

    private val ticks = HashMap<Int, TimedRing>()

    /** Puts these rows on the paper. Rows that stay keep their ticks; the others are forgotten. */
    @Synchronized internal fun show(rows: List<Row>) {
        if (rows == this.rows) return
        val keys = rows.mapTo(HashSet()) { it.key }
        ticks.keys.retainAll(keys)
        this.rows = rows
    }

    @Synchronized internal fun asking(key: Int?) { asking = key }

    /** One question to the row [key] got this [kind] of answer, [bytes] long, at [tMs]. */
    @Synchronized internal fun answered(key: Int, kind: Int, bytes: Int, tMs: Long) {
        val ring = ticks.getOrPut(key) { TimedRing(capacity, columns = 2) }
        val bucket = tMs - Math.floorMod(tMs, BUCKET_MS)
        val newest = ring.newest
        if (newest == null || bucket > newest) {
            ring.add(bucket)
            ring.set(KIND, ring.size - 1, kind.toFloat())
            ring.set(BYTES, ring.size - 1, bytes.toFloat())
            return
        }
        // the same 60 ms (or, should an answer come late, the newest tick): the strongest outcome stands
        val at = ring.size - 1
        val was = ring.value(KIND, at).toInt()
        if (kind > was || kind == was && bytes > ring.value(BYTES, at)) {
            ring.set(KIND, at, kind.toFloat())
            ring.set(BYTES, at, bytes.toFloat())
        }
    }

    @Synchronized internal fun clear() {
        ticks.clear()
        rows = emptyList()
        asking = null
    }

    /** Copies the ticks of row [key] between two moments, oldest first. */
    @Synchronized fun read(key: Int, fromMs: Long, into: Ticks, untilMs: Long = Long.MAX_VALUE) {
        into.count = 0
        val ring = ticks[key] ?: return
        val end = ring.upTo(untilMs)
        val first = maxOf(ring.before(fromMs), end - into.tMs.size)
        into.count = maxOf(end - first, 0)
        for (k in 0 until into.count) {
            into.tMs[k] = ring.time(first + k)
            into.kind[k] = ring.value(KIND, first + k).toInt()
            into.bytes[k] = ring.value(BYTES, first + k).toInt()
        }
    }

    companion object {
        const val NO_REPLY = 0
        const val REFUSED = 1
        const val ANSWERED = 2

        /** The row of the first check, and of the sweep for modules. Module rows are keyed by their request id. */
        const val CHECK = -1
        const val SWEEP = -2

        /** D36: never more than one line per 60 ms of paper. */
        const val BUCKET_MS = 60L

        /** Ticks remembered for each row: about 15 s of paper, more than fits on any phone. */
        const val KEPT = 256

        private const val KIND = 0
        private const val BYTES = 1
    }
}
