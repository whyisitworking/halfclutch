package dev.cardiag.coach

/**
 * Rule 4: moving, under `belowRpm`, with effort over `effort`, for `holdS`. A chance is each
 * `chanceEveryS` of moving under `chanceBelowRpm` with some effort; at most one finding per chance.
 */
class Straining(rule: Rule) : Detector(rule) {
    private val belowRpm = limit("belowRpm")
    private val effortLimit = limit("effort")
    private val holdMs = limitMs("holdS")
    private val chanceBelowRpm = limit("chanceBelowRpm")
    private val clock = ChanceClock(limitMs("chanceEveryS"))
    private val strain = Hold()

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val effort = m.effort
        val kmh = m.kmh
        if (rpm == null || effort == null || kmh == null) { forget(); return null }
        val moving = kmh >= STANDING_KMH
        // each chance closes as the next opens
        if (clock.tick(m.tMs, moving && rpm < chanceBelowRpm && effort > 0f)) { openChance(); strain.rearm() }
        return if (strain.held(m.tMs, moving && rpm < belowRpm && effort > effortLimit, holdMs)) finding(m) else null
    }

    override fun forget() {
        clock.lose()
        strain.clear()
    }

    override fun reset() {
        super.reset()
        clock.reset()
        strain.reset()
    }
}

/**
 * Rule 5: over `aboveRpm` with coolant under `belowC`, for `holdS`. A chance is each `chanceEveryS`
 * of the engine running cold; at most one finding per chance. (`belowC` is the coach's own bar for
 * "cold"; the live stats use the car profile's own, higher bar for when the engine counts as warm.)
 */
class ColdRevs(rule: Rule) : Detector(rule) {
    private val aboveRpm = limit("aboveRpm")
    private val belowC = limit("belowC")
    private val holdMs = limitMs("holdS")
    private val clock = ChanceClock(limitMs("chanceEveryS"))
    private val revving = Hold()

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val coolant = m.coolant
        if (rpm == null || coolant == null) { forget(); return null }
        val cold = coolant < belowC
        if (clock.tick(m.tMs, cold && rpm >= RUNNING_RPM)) { openChance(); revving.rearm() }
        return if (revving.held(m.tMs, cold && rpm > aboveRpm, holdMs)) finding(m) else null
    }

    override fun forget() {
        clock.lose()
        revving.clear()
    }

    override fun reset() {
        super.reset()
        clock.reset()
        revving.reset()
    }
}

/** Rule 10: standing at a stop with the engine running for more than `idleS`. A chance is each stop of `chanceS` or more. */
class LongIdle(rule: Rule) : Detector(rule) {
    private val idleMs = limitMs("idleS")
    private val chanceMs = limitMs("chanceS")
    private val stops = Stops()
    private val idle = Hold()
    private var chanceTaken = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        if (rpm == null || kmh == null) { forget(); return null }
        if (stops.hear(m.tMs, kmh)) { closeChance(); chanceTaken = false; idle.rearm() }
        if (!stops.stopped) closeChance() // the stop is over
        val on = kmh < STANDING_KMH && rpm >= RUNNING_RPM
        val idled = idle.track(m.tMs, on) ?: return null
        if (!stops.stopped) return null
        if (!chanceTaken && idled >= chanceMs) { openChance(); chanceTaken = true }
        return if (idle.claim(idled, idleMs + 1)) finding(m) else null // more than idleS
    }

    override fun forget() {
        dropChance()
        stops.reset()
        idle.clear()
    }

    override fun reset() {
        super.reset()
        idle.reset()
        chanceTaken = false
    }
}
