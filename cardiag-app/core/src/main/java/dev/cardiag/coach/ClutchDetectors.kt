package dev.cardiag.coach

/** Rule 1: standing at a stop, engine running, clutch down for `holdS` or more. One chance per stop. */
class ClutchWaiting(rule: Rule) : Detector(rule) {
    private val holdMs = limitMs("holdS")
    private val stops = Stops()
    private var downSince: Long? = null
    private var told = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        val clutch = m.clutch
        if (rpm == null || kmh == null || clutch == null) { forget(); return null }
        if (stops.hear(m.tMs, kmh)) { chances++; told = false }
        if (!clutch || kmh >= STANDING_KMH || rpm < RUNNING_RPM) { downSince = null; return null }
        val since = downSince ?: m.tMs.also { downSince = it }
        if (!stops.stopped || told || m.tMs - since < holdMs) return null
        told = true
        return finding(m)
    }

    private fun forget() {
        stops.reset()
        downSince = null
    }

    override fun reset() {
        super.reset()
        forget()
        told = false
    }
}

/**
 * Rule 2: a clutch press that starts above `movingKmh` and is held more than `holdS`. Decided when
 * the clutch comes up or `stopWithinS` after the press. A press during which the car slowed under
 * 3 km/h was a stop (rule 6), so it is neither a chance nor a finding.
 */
class RidingClutch(rule: Rule) : Detector(rule) {
    private val holdMs = limitMs("holdS")
    private val movingKmh = limit("movingKmh")
    private val decideMs = limitMs("stopWithinS")
    private var wasDown: Boolean? = null
    private var pressAt: Long? = null
    private var slowest = 0f

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val clutch = m.clutch
        if (kmh == null || clutch == null) { forget(); return null }
        if (clutch && wasDown == false && kmh > movingKmh) { pressAt = m.tMs; slowest = kmh }
        wasDown = clutch
        val at = pressAt ?: return null
        slowest = minOf(slowest, kmh)
        if (clutch && m.tMs - at < decideMs) return null
        pressAt = null
        if (slowest < NEAR_STOP_KMH) return null
        chances++
        return if (m.tMs - at > holdMs) finding(m) else null
    }

    private fun forget() {
        wasDown = null
        pressAt = null
    }

    override fun reset() {
        super.reset()
        forget()
    }

    private companion object {
        const val NEAR_STOP_KMH = 3f
    }
}

/**
 * Rule 3: clutch down with the accelerator over `pedalPct` together for more than `holdS`. A press
 * that starts standing, or within `pullAwayS` of leaving a standstill, is a pull-away and not
 * counted. A chance is each other press that has the accelerator over `pedalPct` at some point.
 */
class SlippingClutch(rule: Rule) : Detector(rule) {
    private val holdMs = limitMs("holdS")
    private val pedalPct = limit("pedalPct")
    private val pullAwayMs = limitMs("pullAwayS")
    private var wasDown: Boolean? = null
    private var wasStanding = false
    private var leftStandstillAt: Long? = null
    private var counting = false
    private var chanceTaken = false
    private var told = false
    private var togetherSince: Long? = null

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val clutch = m.clutch
        val pedal = m.pedal
        if (kmh == null || clutch == null || pedal == null) { forget(); return null }
        val standing = kmh < STANDING_KMH
        if (standing) leftStandstillAt = null else if (wasStanding) leftStandstillAt = m.tMs
        wasStanding = standing
        if (clutch && wasDown == false) {
            val left = leftStandstillAt
            counting = !standing && (left == null || m.tMs - left > pullAwayMs)
            chanceTaken = false
            told = false
            togetherSince = null
        }
        wasDown = clutch
        if (!clutch || !counting) { counting = false; return null }
        if (pedal <= pedalPct) { togetherSince = null; return null }
        if (!chanceTaken) { chances++; chanceTaken = true }
        val since = togetherSince ?: m.tMs.also { togetherSince = it }
        if (told || m.tMs - since <= holdMs) return null
        told = true
        return finding(m)
    }

    private fun forget() {
        wasDown = null
        wasStanding = false
        leftStandstillAt = null
        counting = false
        togetherSince = null
    }

    override fun reset() {
        super.reset()
        forget()
        chanceTaken = false
        told = false
    }
}

/**
 * Rule 6: the clutch went down above `aboveKmh` and stayed down until the car stood. Decided when
 * the stop is. A chance is each stop that the car was above `aboveKmh` within `stopWithinS` of.
 */
class EarlyClutch(rule: Rule) : Detector(rule) {
    private val aboveKmh = limit("aboveKmh")
    private val withinMs = limitMs("stopWithinS")
    private val stops = Stops()
    private var wasDown: Boolean? = null
    private var pressKmh: Float? = null
    private var lastAboveAt: Long? = null
    private var earlyAtStand = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val clutch = m.clutch
        if (kmh == null || clutch == null) { forget(); return null }
        if (kmh > aboveKmh) lastAboveAt = m.tMs
        if (!clutch) pressKmh = null else if (wasDown == false) pressKmh = kmh
        wasDown = clutch
        val stop = stops.hear(m.tMs, kmh)
        val standAt = stops.standingSinceMs ?: return null
        // the state of the clutch as the car came to stand
        if (standAt == m.tMs) earlyAtStand = (pressKmh ?: 0f) > aboveKmh
        if (!stop) return null
        val above = lastAboveAt ?: return null
        if (standAt - above > withinMs) return null
        chances++
        return if (earlyAtStand) finding(m) else null
    }

    private fun forget() {
        stops.reset()
        wasDown = null
        pressKmh = null
        lastAboveAt = null
        earlyAtStand = false
    }

    override fun reset() {
        super.reset()
        forget()
    }
}
