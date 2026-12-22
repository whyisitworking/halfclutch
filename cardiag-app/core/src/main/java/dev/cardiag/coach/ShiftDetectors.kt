package dev.cardiag.coach

/**
 * Judges a change up once [RoughShift] has closed its chance on it, so what counts as a change up, a rough one and the
 * easy band are said in one place. It adds the revs and the pedal the clutch went down with, and how long it was down.
 */
abstract class AfterUpshift(rule: Rule) : Detector(rule) {
    private val down = Edge()
    private var pressAt = 0L
    protected var pressRpm = 0f
        private set
    protected var heldMs = 0L
        private set
    private var good: Boolean? = null

    /** Whether the change up just done is one to notice; [smooth] if it was not rough. */
    protected abstract fun judge(smooth: Boolean, low: Float, high: Float): Boolean

    /** The clutch went down at [m]. */
    protected open fun pressed(m: Moment) {}

    override fun other(d: Detector, clean: Boolean) {
        if (d is RoughShift) good = judge(clean, d.rule.limits.getValue("easyLowRpm"), d.rule.limits.getValue("easyHighRpm"))
    }

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val clutch = m.clutch
        if (rpm == null || clutch == null) { forget(); return null }
        when (down.update(clutch)) {
            true -> { pressAt = m.tMs; pressRpm = rpm; pressed(m) }
            false -> heldMs = m.tMs - pressAt
            null -> Unit
        }
        val now = good ?: return null
        good = null
        return decided(m, now)
    }

    override fun forget() {
        down.clear()
        good = null
    }
}

/** Praise: a smooth change up in the easy band, the clutch down for `quickS` at most. A chance is each change up. */
class GoodChange(rule: Rule) : AfterUpshift(rule) {
    private val quickMs = limitMs("quickS")

    override fun judge(smooth: Boolean, low: Float, high: Float) = smooth && pressRpm in low..high && heldMs <= quickMs
}

/**
 * A change up over the easy band, with the pedal at `lightPct` or under all through the `beforeS` before it: the driver
 * was in no hurry. A chance is each change up.
 */
class LateUpshift(rule: Rule) : AfterUpshift(rule) {
    private val lightPct = limit("lightPct")
    private val beforeMs = limitMs("beforeS")
    private var heavyAt: Long? = null
    private var light = false

    override fun judge(smooth: Boolean, low: Float, high: Float) = pressRpm > high && light

    override fun pressed(m: Moment) { light = heavyAt.let { it == null || m.tMs - it > beforeMs } }

    override fun step(m: Moment, recent: Recent): Finding? {
        // a pedal not known may have been heavy
        if (m.pedal == null || m.pedal > lightPct) heavyAt = m.tMs
        return super.step(m, recent)
    }

    override fun reset() {
        super.reset()
        heavyAt = null
    }
}
