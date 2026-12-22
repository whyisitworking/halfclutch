package dev.cardiag.coach

import kotlin.math.abs

/**
 * A bend: turning at `bendRadS` or more, over `fromKmh`, for `bendS`. The sideways pull is the turn rate times the road
 * speed; over `mostMs2` no car holds the road, so the phone was moved and nothing is judged. A chance is each bend, with
 * at most one finding.
 */
abstract class Bend(rule: Rule) : Detector(rule) {
    private val bendRadS = limit("bendRadS")
    private val fromKmh = limit("fromKmh")
    private val bendMs = limitMs("bendS")
    private val mostMs2 = limit("mostMs2")
    private val holdMs = limitMs("holdS")
    private val bend = Hold()
    private val hard = Hold()
    private var counted = false

    /** In a bend now. */
    val turning get() = counted

    /** Null when a signal it needs is unknown. */
    protected abstract fun hard(m: Moment, sideMs2: Float): Boolean?

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val rate = m.turnRate?.let(::abs)
        val side = if (kmh == null || rate == null) null else rate * kmh / 3.6f
        val on = side?.let { hard(m, it) }
        if (kmh == null || rate == null || on == null || side > mostMs2) { dropChance(); forget(); return null }
        val turned = bend.track(m.tMs, rate >= bendRadS && kmh >= fromKmh)
        if (turned == null) { closeChance(); counted = false; hard.reset(); return null }
        if (!counted && turned >= bendMs) { counted = true; openChance() }
        val held = hard.track(m.tMs, on) ?: return null
        return if (hard.claim(held, holdMs, counted)) finding(m) else null
    }

    override fun forget() {
        bend.clear()
        hard.reset()
        counted = false
    }
}

/** A bend with a sideways pull of `fastMs2` or more for `holdS`. */
class FastBend(rule: Rule) : Bend(rule) {
    private val fastMs2 = limit("fastMs2")

    override fun hard(m: Moment, sideMs2: Float) = sideMs2 >= fastMs2
}

/** The brake on for `holdS` in a bend, with a sideways pull of `pullMs2` or more. */
class BrakeInBend(rule: Rule) : Bend(rule) {
    private val pullMs2 = limit("pullMs2")

    override fun hard(m: Moment, sideMs2: Float) = m.brake?.let { it && sideMs2 >= pullMs2 }
}
