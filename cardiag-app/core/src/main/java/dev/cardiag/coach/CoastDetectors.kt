package dev.cardiag.coach

/** What the revs say of the gear while the car rolls with the foot off the accelerator. */
enum class Gear { IN, OUT, UNSURE }

/**
 * Rolling at `fromKmh` or more with the accelerator at `restPct` or under, clutch up and brake off. At `gearedRpm` or
 * more only the road can be turning the engine, even a cold one: it is in gear. Idling, at `idleRpm` or under and slower
 * than `lowestRpmPerKmh`, which is slower than a tall top gear would turn it, it is out of gear. In between, nothing is
 * said either way.
 */
abstract class Rolling(rule: Rule) : Detector(rule) {
    private val restPct = limit("restPct")
    private val fromKmh = limit("fromKmh")
    private val gearedRpm = limit("gearedRpm")
    private val idleRpm = limit("idleRpm")
    private val lowestRpmPerKmh = limit("lowestRpmPerKmh")

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        val pedal = m.pedal
        val clutch = m.clutch
        val brake = m.brake
        if (rpm == null || kmh == null || pedal == null || clutch == null || brake == null) { forget(); return null }
        val rolling = pedal <= restPct && !clutch && !brake && kmh >= fromKmh && rpm >= RUNNING_RPM
        val gear = when {
            !rolling -> null
            rpm >= gearedRpm -> Gear.IN
            rpm <= idleRpm && rpm < lowestRpmPerKmh * kmh -> Gear.OUT
            else -> Gear.UNSURE
        }
        return roll(m, gear, brake && kmh >= fromKmh)
    }

    /** One moment: the [gear] while rolling, null when not; or the [brake] on at speed. */
    protected abstract fun roll(m: Moment, gear: Gear?, brake: Boolean): Finding?
}

/** Praise: rolled in gear for `coastS` or more, then the brake. A chance is each brake press at speed. */
class EarlyLift(rule: Rule) : Rolling(rule) {
    private val coastMs = limitMs("coastS")
    private val coast = Hold()
    private val braked = Edge()
    private var lastMs = 0L

    override fun roll(m: Moment, gear: Gear?, brake: Boolean): Finding? {
        val before = lastMs
        lastMs = coast.track(m.tMs, gear == Gear.IN) ?: 0L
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

    override fun roll(m: Moment, gear: Gear?, brake: Boolean): Finding? {
        val before = lastMs
        lastMs = coast.track(m.tMs, gear == Gear.IN) ?: 0L
        return if (lastMs == 0L && before >= holdMs && !brake) decided(m, true) else null
    }

    override fun forget() {
        coast.clear()
        lastMs = 0L
    }
}

/**
 * Rolling out of gear for `holdS`. With the clutch down instead it is [RidingClutch]'s or [EarlyClutch]'s. A chance is
 * each roll that was surely in gear, or surely out of it, for `holdS` or more; at most one finding per roll.
 */
class CoastingNeutral(rule: Rule) : Rolling(rule) {
    private val holdMs = limitMs("holdS")
    private val geared = Hold()
    private val neutral = Hold()
    private var inGear = false
    private var told = false

    override fun roll(m: Moment, gear: Gear?, brake: Boolean): Finding? {
        if ((geared.track(m.tMs, gear == Gear.IN) ?: 0L) >= holdMs) inGear = true
        val out = neutral.track(m.tMs, gear == Gear.OUT) ?: 0L
        if (gear == null) {
            val clean = inGear && !told
            inGear = false
            told = false
            return if (clean) decided(m, false) else null
        }
        if (told || out < holdMs) return null
        told = true
        return decided(m, true)
    }

    override fun forget() {
        geared.clear()
        neutral.clear()
        inGear = false
        told = false
    }
}
