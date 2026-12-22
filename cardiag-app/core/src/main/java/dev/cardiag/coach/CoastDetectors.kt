package dev.cardiag.coach

/** Rolling at `fromKmh` or more with the pedal at `restPct` or under, clutch up and brake off. In gear, the road turns the engine: at least `inGearRpmPerKmh`. */
abstract class Rolling(rule: Rule) : Detector(rule) {
    private val restPct = limit("restPct")
    private val fromKmh = limit("fromKmh")
    private val inGear = limit("inGearRpmPerKmh")

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        val pedal = m.pedal
        val clutch = m.clutch
        val brake = m.brake
        if (rpm == null || kmh == null || pedal == null || clutch == null || brake == null) { forget(); return null }
        val rolling = pedal <= restPct && !clutch && !brake && kmh >= fromKmh && rpm >= RUNNING_RPM
        return roll(m, rolling, geared = rolling && rpm >= inGear * kmh, brake && kmh >= fromKmh)
    }

    /** One moment: [rolling], and if so [geared]; or the [brake] on at speed. */
    protected abstract fun roll(m: Moment, rolling: Boolean, geared: Boolean, brake: Boolean): Finding?
}

/** Praise: rolled in gear for `coastS` or more, then the brake. A chance is each brake press at speed. */
class EarlyLift(rule: Rule) : Rolling(rule) {
    private val coastMs = limitMs("coastS")
    private val coast = Hold()
    private val braked = Edge()
    private var lastMs = 0L

    override fun roll(m: Moment, rolling: Boolean, geared: Boolean, brake: Boolean): Finding? {
        val before = lastMs
        lastMs = coast.track(m.tMs, geared) ?: 0L
        if (braked.update(brake) != true) return null
        return decided(m, before >= coastMs)
    }

    override fun forget() {
        coast.clear()
        braked.clear()
        lastMs = 0L
    }
}

/** Praise: rolled in gear for `holdS` or more, ending any way but the brake, which is [EarlyLift]'s. Told as it ends. */
class Coasting(rule: Rule) : Rolling(rule) {
    private val holdMs = limitMs("holdS")
    private val coast = Hold()
    private var lastMs = 0L

    override fun roll(m: Moment, rolling: Boolean, geared: Boolean, brake: Boolean): Finding? {
        val before = lastMs
        lastMs = coast.track(m.tMs, geared) ?: 0L
        return if (lastMs == 0L && before >= holdMs && !brake) decided(m, true) else null
    }

    override fun forget() {
        coast.clear()
        lastMs = 0L
    }
}

/**
 * Rolling out of gear for `holdS`: the engine idles, slower than any gear would turn it. With the clutch down instead it
 * is [RidingClutch]'s or [EarlyClutch]'s. A chance is each roll of `holdS` or more; at most one finding per roll.
 */
class CoastingNeutral(rule: Rule) : Rolling(rule) {
    private val holdMs = limitMs("holdS")
    private val roll = Hold()
    private val neutral = Hold()
    private var lastMs = 0L
    private var told = false

    override fun roll(m: Moment, rolling: Boolean, geared: Boolean, brake: Boolean): Finding? {
        val rolled = lastMs
        lastMs = roll.track(m.tMs, rolling) ?: 0L
        val free = neutral.track(m.tMs, rolling && !geared)
        if (!rolling) {
            val counted = told
            told = false
            return if (rolled >= holdMs && !counted) decided(m, false) else null
        }
        if (told || free == null || free < holdMs) return null
        told = true
        return decided(m, true)
    }

    override fun forget() {
        roll.clear()
        neutral.clear()
        lastMs = 0L
        told = false
    }
}
