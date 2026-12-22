package dev.cardiag.coach

/**
 * Lesson rule: the pedal rises from `restPct` or under to `jabPct` or over within `withinS`, while
 * moving. A chance is each press that starts above `restPct`; at most one finding per press.
 */
class PedalJab(rule: Rule) : Detector(rule) {
    private val restPct = limit("restPct")
    private val jabPct = limit("jabPct")
    private val withinMs = limitMs("withinS")
    private val pressed = Edge()
    private var restAt = 0L
    private var open = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val pedal = m.pedal
        val kmh = m.kmh
        if (pedal == null || kmh == null) { forget(); return null }
        val down = pedal > restPct
        if (!down) { restAt = m.tMs; open = false; closeChance() }
        if (pressed.update(down) == true && kmh >= STANDING_KMH) { openChance(); open = true }
        if (!open) return null
        // past its window the press was not a jab: its chance closes clean
        if (m.tMs - restAt > withinMs) { open = false; closeChance(); return null }
        if (pedal < jabPct) return null
        open = false
        return finding(m)
    }

    override fun forget() {
        dropChance()
        pressed.clear()
        open = false
    }

    override fun reset() {
        super.reset()
        restAt = 0L
    }
}

/**
 * Over `movingKmh`, the pedal falls from `liftPct` or over to `restPct` or under within
 * `withinS`. A chance is each lift to `restPct` or under; it shows a gentle one only if the pedal was at `liftPct` or over
 * within the `easedS` before, for a lift from hardly pressed is never sudden.
 */
class SuddenLift(rule: Rule) : Detector(rule) {
    private val restPct = limit("restPct")
    private val liftPct = limit("liftPct")
    private val withinMs = limitMs("withinS")
    private val movingKmh = limit("movingKmh")
    private val easedMs = limitMs("easedS")
    private val pressed = Edge()
    private var farDownAt: Long? = null

    override fun step(m: Moment, recent: Recent): Finding? {
        val pedal = m.pedal
        val kmh = m.kmh
        if (pedal == null || kmh == null) { forget(); return null }
        if (pedal >= liftPct) farDownAt = m.tMs
        if (pressed.update(pedal > restPct) != false || kmh <= movingKmh) return null
        val before = recent.at(m.tMs - withinMs)?.pedal
        return decided(m, before != null && before >= liftPct, shows = farDownAt.let { it != null && m.tMs - it <= easedMs })
    }

    override fun forget() {
        pressed.clear()
        farDownAt = null
    }
}

/**
 * Road speed falls `dropKmh` or more over `overS` with the accelerator above `pedalPct` throughout, the brake off and
 * the clutch up. On a climb the engine works and the car slows all the same, so an accelerator over `lightPct` or an
 * effort over `lowEffort` at any point makes it no chance. A chance is each other such slowing with the brake off and the
 * clutch up for all of it; it shows the habit mended only with the foot off as it is judged. At most one finding per slowing.
 */
class SlowingOnPower(rule: Rule) : Detector(rule) {
    private val dropKmh = limit("dropKmh")
    private val overMs = limitMs("overS")
    private val pedalPct = limit("pedalPct")
    private val lightPct = limit("lightPct")
    private val lowEffort = limit("lowEffort")
    private val slowing = Edge()
    private val onPower = Hold()
    private val coasting = Hold()

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh
        val pedal = m.pedal
        val brake = m.brake
        val clutch = m.clutch
        if (kmh == null || pedal == null || brake == null || clutch == null) { forget(); return null }
        // effort not known may be high
        val free = !brake && !clutch && pedal <= lightPct && (m.effort ?: 1f) <= lowEffort
        val powered = onPower.track(m.tMs, pedal > pedalPct && free)
        val unbraked = coasting.track(m.tMs, free)
        val before = recent.at(m.tMs - overMs)?.kmh
        if (slowing.update(before != null && before - kmh >= dropKmh) != true) return null
        if (unbraked == null || unbraked < overMs) return null
        return decided(m, powered != null && powered >= overMs, shows = powered == null)
    }

    override fun forget() {
        slowing.clear()
        onPower.clear()
        coasting.clear()
    }
}

/**
 * Lesson rule: effort of `effort` or more for `holdS` with coolant under `belowC`. A chance is each
 * `chanceEveryS` of running cold; at most one finding per chance.
 */
class ColdEffort(rule: Rule) : Detector(rule) {
    private val effortLimit = limit("effort")
    private val holdMs = limitMs("holdS")
    private val belowC = limit("belowC")
    private val clock = ChanceClock(limitMs("chanceEveryS"))
    private val working = Hold()

    override fun step(m: Moment, recent: Recent): Finding? {
        val effort = m.effort
        val coolant = m.coolant
        if (effort == null || coolant == null) { forget(); return null }
        val cold = coolant < belowC
        if (clock.tick(m.tMs, cold)) { openChance(); working.rearm() }
        return if (working.held(m.tMs, cold && effort >= effortLimit, holdMs)) finding(m) else null
    }

    override fun forget() {
        clock.lose()
        working.clear()
    }

    override fun reset() {
        super.reset()
        clock.reset()
        working.reset()
    }
}
