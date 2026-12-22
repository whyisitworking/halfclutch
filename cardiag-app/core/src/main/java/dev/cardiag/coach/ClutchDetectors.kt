package dev.cardiag.coach

/**
 * Rule 1: standing at a stop, engine running, clutch down for `holdS` or more. A chance is each
 * stop where the engine has run standing for `holdS`, so the habit could have shown; it shows the habit mended only if the
 * clutch was up at some point of the wait.
 */
class ClutchWaiting(rule: Rule) : Detector(rule) {
    private val holdMs = limitMs("holdS")
    private val stops = Stops()
    private val idle = Hold()
    private val down = Hold()
    private var chanceTaken = false
    private var clutchUp = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        val clutch = m.clutch
        if (rpm == null || kmh == null || clutch == null) { forget(); return null }
        if (stops.hear(m.tMs, kmh)) { closeChance(clutchUp); chanceTaken = false; clutchUp = false; down.rearm() }
        if (!stops.stopped) closeChance(clutchUp) // the stop is over
        val waiting = kmh < STANDING_KMH && rpm >= RUNNING_RPM
        if (waiting && stops.stopped && !clutch) clutchUp = true
        val idled = idle.track(m.tMs, waiting)
        if (idled != null && stops.stopped && !chanceTaken && idled >= holdMs) { openChance(); chanceTaken = true }
        return if (down.held(m.tMs, waiting && clutch, holdMs, stops.stopped)) finding(m) else null
    }

    override fun forget() {
        dropChance()
        stops.reset()
        idle.clear()
        down.clear()
    }

    override fun reset() {
        super.reset()
        down.reset()
        chanceTaken = false
        clutchUp = false
    }
}

/**
 * Rule 2: a clutch press that starts above `movingKmh` and is held more than `holdS`, decided when
 * the clutch comes up. If the car stood (under 3 km/h) at any point while the clutch was down, it
 * was a stop (rule 6), so it is neither a chance nor a finding.
 */
class RidingClutch(rule: Rule) : Detector(rule) {
    private val holdMs = limitMs("holdS")
    private val movingKmh = limit("movingKmh")
    private val nearStopKmh = limit("nearStopKmh")
    private val down = Edge()
    private var pressAt: Long? = null
    private var stood = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val clutch = m.clutch
        if (kmh == null || clutch == null) { forget(); return null }
        if (down.update(clutch) == true && kmh > movingKmh) { pressAt = m.tMs; stood = false }
        val at = pressAt ?: return null
        if (kmh < nearStopKmh) stood = true
        if (clutch) return null
        pressAt = null
        if (stood) return null
        return decided(m, m.tMs - at > holdMs)
    }

    override fun forget() {
        down.clear()
        pressAt = null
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
    private val down = Edge()
    private val standingEdge = Edge()
    private val together = Hold()
    private var leftStandstillAt: Long? = null
    private var counting = false
    private var chanceTaken = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val clutch = m.clutch
        val pedal = m.pedal
        if (kmh == null || clutch == null || pedal == null) { forget(); return null }
        val standing = kmh < STANDING_KMH
        val stoodUp = standingEdge.update(standing)
        if (standing) leftStandstillAt = null else if (stoodUp == false) leftStandstillAt = m.tMs
        if (down.update(clutch) == true) {
            val left = leftStandstillAt
            counting = !standing && (left == null || m.tMs - left > pullAwayMs)
            chanceTaken = false
            together.reset()
        }
        if (!clutch || !counting) { counting = false; closeChance(); return null }
        val on = pedal > pedalPct
        if (on && !chanceTaken) { openChance(); chanceTaken = true }
        return if (together.held(m.tMs, on, holdMs + 1)) finding(m) else null // more than holdS
    }

    override fun forget() {
        dropChance()
        down.clear()
        standingEdge.clear()
        leftStandstillAt = null
        counting = false
        together.clear()
    }

    override fun reset() {
        super.reset()
        together.reset()
        chanceTaken = false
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
    private val down = Edge()
    private var pressKmh: Float? = null
    private var lastAboveAt: Long? = null
    private var earlyAtStand = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val clutch = m.clutch
        if (kmh == null || clutch == null) { forget(); return null }
        if (kmh > aboveKmh) lastAboveAt = m.tMs
        val pressed = down.update(clutch) == true
        if (!clutch) pressKmh = null else if (pressed) pressKmh = kmh
        val stop = stops.hear(m.tMs, kmh)
        val standAt = stops.standingSinceMs ?: return null
        // the state of the clutch as the car came to stand
        if (standAt == m.tMs) earlyAtStand = (pressKmh ?: 0f) > aboveKmh
        if (!stop) return null
        val above = lastAboveAt ?: return null
        if (standAt - above > withinMs) return null
        return decided(m, earlyAtStand)
    }

    override fun forget() {
        stops.reset()
        down.clear()
        pressKmh = null
        lastAboveAt = null
        earlyAtStand = false
    }
}
