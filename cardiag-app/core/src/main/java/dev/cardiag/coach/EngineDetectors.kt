package dev.cardiag.coach

/**
 * Rule 4: moving, under `belowRpm`, with effort over `effort`, for `holdS`. A chance is each 10 s
 * of moving under 1,500 rpm with some effort; at most one finding per chance.
 */
class Straining(rule: Rule) : Detector(rule) {
    private val belowRpm = limit("belowRpm")
    private val effortLimit = limit("effort")
    private val holdMs = limitMs("holdS")
    private val clock = ChanceClock(CHANCE_EVERY_MS)
    private var since: Long? = null
    private var told = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val effort = m.effort
        val kmh = m.kmh
        if (rpm == null || effort == null || kmh == null) { forget(); return null }
        val moving = kmh >= STANDING_KMH
        if (clock.tick(m.tMs, moving && rpm < CHANCE_RPM && effort > 0f)) { chances++; told = false }
        if (!moving || rpm >= belowRpm || effort <= effortLimit) { since = null; return null }
        val start = since ?: m.tMs.also { since = it }
        if (told || m.tMs - start < holdMs) return null
        told = true
        return finding(m)
    }

    private fun forget() {
        clock.lose()
        since = null
    }

    override fun reset() {
        super.reset()
        clock.reset()
        since = null
        told = false
    }

    private companion object {
        const val CHANCE_RPM = 1_500f
        const val CHANCE_EVERY_MS = 10_000L
    }
}

/**
 * Rule 5: over `aboveRpm` with coolant under `belowC`, for `holdS`. A chance is each 30 s of the
 * engine running cold; at most one finding per chance.
 */
class ColdRevs(rule: Rule) : Detector(rule) {
    private val aboveRpm = limit("aboveRpm")
    private val belowC = limit("belowC")
    private val holdMs = limitMs("holdS")
    private val clock = ChanceClock(CHANCE_EVERY_MS)
    private var since: Long? = null
    private var told = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val coolant = m.coolant
        if (rpm == null || coolant == null) { forget(); return null }
        val cold = coolant < belowC
        if (clock.tick(m.tMs, cold && rpm >= RUNNING_RPM)) { chances++; told = false }
        if (!cold || rpm <= aboveRpm) { since = null; return null }
        val start = since ?: m.tMs.also { since = it }
        if (told || m.tMs - start < holdMs) return null
        told = true
        return finding(m)
    }

    private fun forget() {
        clock.lose()
        since = null
    }

    override fun reset() {
        super.reset()
        clock.reset()
        since = null
        told = false
    }

    private companion object {
        const val CHANCE_EVERY_MS = 30_000L
    }
}

/** Rule 10: standing at a stop with the engine running for more than `idleS`. A chance is each stop of 20 s or more. */
class LongIdle(rule: Rule) : Detector(rule) {
    private val idleMs = limitMs("idleS")
    private val stops = Stops()
    private var idleSince: Long? = null
    private var chanceTaken = false
    private var told = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        if (rpm == null || kmh == null) { forget(); return null }
        if (stops.hear(m.tMs, kmh)) { chanceTaken = false; told = false }
        if (kmh >= STANDING_KMH || rpm < RUNNING_RPM) { idleSince = null; return null }
        val since = idleSince ?: m.tMs.also { idleSince = it }
        if (!stops.stopped) return null
        val idled = m.tMs - since
        if (!chanceTaken && idled >= CHANCE_MS) { chances++; chanceTaken = true }
        if (told || idled <= idleMs) return null
        told = true
        return finding(m)
    }

    private fun forget() {
        stops.reset()
        idleSince = null
    }

    override fun reset() {
        super.reset()
        forget()
        chanceTaken = false
        told = false
    }

    private companion object {
        const val CHANCE_MS = 20_000L
    }
}
