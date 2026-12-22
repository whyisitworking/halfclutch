package dev.cardiag.coach

import kotlin.math.abs

/**
 * A stretch at `fromKmh` or more where road speed stays within `withinKmh`, brake off and clutch up. It counts the
 * accelerator's swings: each time it turns back by `swingPct` or more. It starts again as soon as any of that breaks.
 */
abstract class Cruise(rule: Rule) : Detector(rule) {
    private val fromKmh = limit("fromKmh")
    private val withinKmh = limit("withinKmh")
    private val swingPct = limit("swingPct")
    private var since: Long? = null
    private var lowKmh = 0f
    private var highKmh = 0f
    private var turn = 0f
    private var rising: Boolean? = null

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val pedal = m.pedal
        if (kmh == null || pedal == null || m.clutch == null || m.brake == null) { dropChance(); forget(); return null }
        if (m.clutch || m.brake || kmh < fromKmh) { over(); return null }
        lowKmh = minOf(lowKmh, kmh)
        highKmh = maxOf(highKmh, kmh)
        if (since != null && highKmh - lowKmh > withinKmh) over()
        val start = since ?: m.tMs.also {
            since = it
            lowKmh = kmh
            highKmh = kmh
            turn = pedal
            rising = null
        }
        return cruise(m, m.tMs - start, swung(pedal))
    }

    /** One moment of the stretch, [heldMs] into it; [swung] if the accelerator has just turned back. */
    protected abstract fun cruise(m: Moment, heldMs: Long, swung: Boolean): Finding?

    /** The stretch is over. */
    protected open fun over() {
        closeChance()
        forget()
    }

    private fun swung(pedal: Float): Boolean {
        val up = rising
        if (up == null) {
            if (abs(pedal - turn) >= swingPct) { rising = pedal > turn; turn = pedal }
            return false
        }
        if (if (up) pedal > turn else pedal < turn) { turn = pedal; return false }
        if (abs(pedal - turn) < swingPct) return false
        rising = !up
        turn = pedal
        return true
    }

    override fun forget() { since = null }
}

/**
 * Praise: a steady speed of `mostKmh` or less for `holdS`, with a steady foot: the accelerator turned back `mostSwings`
 * times at most. Never through a bend in which a fault was found. Once a stretch.
 */
class SteadySpeed(rule: Rule) : Cruise(rule) {
    private val holdMs = limitMs("holdS")
    private val mostSwings = limit("mostSwings")
    private val mostKmh = limit(MOST_KMH)
    private var swings = 0
    private var told = false
    private var badBend: Bend? = null

    override fun other(d: Detector, clean: Boolean, atMs: Long) { if (d is Bend && !clean) badBend = d }

    override fun cruise(m: Moment, heldMs: Long, swung: Boolean): Finding? {
        if (swung) swings++
        val bad = badBend != null
        if (badBend?.turning == false) badBend = null
        if (bad || swings > mostSwings || (m.kmh ?: 0f) > mostKmh) { over(); return null }
        if (told || heldMs < holdMs) return null
        told = true
        return decided(m, true)
    }

    override fun forget() {
        super.forget()
        swings = 0
        told = false
    }

    override fun reset() {
        super.reset()
        badBend = null
    }
}

/** The accelerator goes up and down, `swings` times within `withinS`, while the speed stays the same. A chance is each stretch of `chanceS` or more. */
class RestlessPedal(rule: Rule) : Cruise(rule) {
    private val most = limit("swings").toInt()
    private val withinMs = limitMs("withinS")
    private val chanceMs = limitMs("chanceS")
    private val at = ArrayDeque<Long>()
    private var counted = false
    private var told = false

    override fun cruise(m: Moment, heldMs: Long, swung: Boolean): Finding? {
        if (!counted && heldMs >= chanceMs) { counted = true; openChance() }
        if (swung) at.addLast(m.tMs)
        while (at.isNotEmpty() && m.tMs - at.first() > withinMs) at.removeFirst()
        if (told || !counted || at.size < most) return null
        told = true
        return finding(m)
    }

    override fun forget() {
        super.forget()
        at.clear()
        counted = false
        told = false
    }
}

/** `presses` of the brake within `withinS`, all over `movingKmh`. A chance is each spell of `withinS` that starts with a press. */
class BrakeTaps(rule: Rule) : Detector(rule) {
    private val most = limit("presses").toInt()
    private val withinMs = limitMs("withinS")
    private val movingKmh = limit("movingKmh")
    private val on = Edge()
    private var since: Long? = null
    private var presses = 0

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val brake = m.brake
        if (kmh == null || brake == null) { dropChance(); forget(); return null }
        since?.let { if (m.tMs - it > withinMs) { since = null; closeChance() } }
        if (on.update(brake) != true || kmh < movingKmh) return null
        if (since == null) { since = m.tMs; presses = 0; openChance() }
        if (++presses < most) return null
        since = null
        return finding(m)
    }

    override fun forget() {
        on.clear()
        since = null
    }
}
