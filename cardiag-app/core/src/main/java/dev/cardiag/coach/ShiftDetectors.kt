package dev.cardiag.coach

/**
 * Judges a change up once [RoughShift] has closed its chance on it, so what counts as a change up, a rough one and the
 * easy band are said in one place. It adds the revs, the speed and the accelerator the clutch went down with, and how
 * long it was down. It is a change up only if the engine then turns slower for the same speed, at `higherGear` of
 * before or less; the clutch down and up in one gear is nothing.
 */
abstract class AfterUpshift(rule: Rule) : Detector(rule) {
    private val higherGear = limit("higherGear")
    private val down = Edge()
    private var pressAt = 0L
    protected var pressRpm = 0f
        private set
    private var pressKmh = 0f
    protected var heldMs = 0L
        private set
    private var limits: Map<String, Float>? = null
    private var smooth = false

    /** Whether the change up just done is one to notice, or null if it is no chance; [smooth] if it was not rough. */
    protected abstract fun judge(smooth: Boolean, low: Float, high: Float): Boolean?

    /** The clutch went down at [m]. */
    protected open fun pressed(m: Moment) {}

    override fun other(d: Detector, clean: Boolean, atMs: Long) {
        if (d is RoughShift) { limits = d.rule.limits; smooth = clean }
    }

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        val clutch = m.clutch
        if (rpm == null || kmh == null || clutch == null) { forget(); return null }
        // the change to judge is over before this moment's own press
        val finding = limits?.let { after(m, it, rpm, kmh, clutch) }
        limits = null
        when (down.update(clutch)) {
            true -> { pressAt = m.tMs; pressRpm = rpm; pressKmh = kmh; pressed(m) }
            false -> heldMs = m.tMs - pressAt
            null -> Unit
        }
        return finding
    }

    private fun after(m: Moment, limits: Map<String, Float>, rpm: Float, kmh: Float, clutch: Boolean): Finding? {
        if (clutch || kmh < STANDING_KMH || rpm / kmh > higherGear * pressRpm / pressKmh) return null
        return decided(m, judge(smooth, limits.getValue("easyLowRpm"), limits.getValue("easyHighRpm")) ?: return null)
    }

    override fun forget() {
        down.clear()
        limits = null
    }
}

/** Praise: a smooth change up in the easy band, the clutch down for `quickS` at most. A chance is each change up. */
class GoodChange(rule: Rule) : AfterUpshift(rule) {
    private val quickMs = limitMs("quickS")

    override fun judge(smooth: Boolean, low: Float, high: Float) = smooth && pressRpm in low..high && heldMs <= quickMs
}

/**
 * A change up over the easy band, with the accelerator at `lightPct` or under all through the `beforeS` before it: the
 * driver was in no hurry. A chance is each change up but those over the band in a hurry, and those before which the
 * accelerator was not known.
 */
class LateUpshift(rule: Rule) : AfterUpshift(rule) {
    private val lightPct = limit("lightPct")
    private val beforeMs = limitMs("beforeS")
    private var heavyAt: Long? = null
    private var unknownAt: Long? = null
    private var light = false
    private var known = false

    override fun judge(smooth: Boolean, low: Float, high: Float) = if (!known || pressRpm > high && !light) null else pressRpm > high

    override fun pressed(m: Moment) {
        light = longAgo(heavyAt, m)
        known = longAgo(unknownAt, m)
    }

    private fun longAgo(at: Long?, m: Moment) = at == null || m.tMs - at > beforeMs

    override fun step(m: Moment, recent: Recent): Finding? {
        if (m.pedal == null) unknownAt = m.tMs else if (m.pedal > lightPct) heavyAt = m.tMs
        return super.step(m, recent)
    }

    override fun reset() {
        super.reset()
        heavyAt = null
        unknownAt = null
    }
}
