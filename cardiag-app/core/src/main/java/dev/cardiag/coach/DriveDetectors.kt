package dev.cardiag.coach

/**
 * Praise: `minutes` on the move, never over `mostKmh`, with no fault found by any other detector. Only time in which
 * every signal the detectors go by is known counts: a fault that can't be seen is not a fault that isn't there. It stays true while the stretch goes on, so
 * the finding is given again every `againS`, counted once, until it can be said.
 */
class CleanStretch(rule: Rule) : Detector(rule) {
    private val stretchMs = (limit("minutes") * 60_000).toLong()
    private val againMs = limitMs("againS")
    private val mostKmh = limit(MOST_KMH)
    private var movedMs = 0L
    private var lastAt: Long? = null
    private var toldAt: Long? = null

    override fun other(d: Detector, clean: Boolean, atMs: Long) { if (!clean && d.rule.kind.fault) again() }

    /** The stretch begins again. */
    private fun again() {
        movedMs = 0L
        toldAt = null
    }

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        if (kmh == null || m.rpm == null || m.pedal == null || m.clutch == null || m.brake == null) { forget(); return null }
        if (kmh > mostKmh) again()
        val spent = lastAt?.let { minOf(m.tMs - it, MAX_GAP_MS) } ?: 0L
        lastAt = m.tMs
        if (kmh < STANDING_KMH) return null
        movedMs += spent
        if (movedMs < stretchMs) return null
        val told = toldAt
        if (told != null && m.tMs - told < againMs) return null
        toldAt = m.tMs
        return if (told == null) decided(m, true) else Finding(rule.id, m.tMs)
    }

    override fun forget() { lastAt = null }

    override fun reset() {
        super.reset()
        again()
    }
}

/**
 * Praise: a habit shows in a clearly smaller share of its chances than on the [last] drive, by `betterBy` or more, with
 * `chances` or more in both. Looked at each time one of its chances closes clean, and given again then until it is said.
 */
class BetterThanLast(rule: Rule) : Detector(rule) {
    private val enough = limit("chances").toInt()
    private val betterBy = limit("betterBy")
    private var better: String? = null

    /** The last drive's tallies, by rule. */
    var last: Map<String, Tally> = emptyMap()

    override fun other(d: Detector, clean: Boolean, atMs: Long) {
        val habit = d.rule.habit ?: return
        if (!clean || d.chances < enough) return
        val before = last[d.rule.id]?.takeIf { it.chances >= enough } ?: return
        if (before.found.toFloat() / before.chances - d.found.toFloat() / d.chances >= betterBy) better = habit
    }

    override fun step(m: Moment, recent: Recent): Finding? {
        val habit = better ?: return null
        better = null
        if (found == 0) decided(m, true)
        return Finding(rule.id, m.tMs, habit)
    }

    override fun forget() { better = null }
}
