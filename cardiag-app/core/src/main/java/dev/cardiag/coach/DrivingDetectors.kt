package dev.cardiag.coach

import kotlin.math.abs

/** Rule 7: the brake goes on within `withinS` of the accelerator falling to `pedalPct` or under. A chance is each brake press. */
class AccelThenBrake(rule: Rule) : Detector(rule) {
    private val pedalPct = limit("pedalPct")
    private val withinMs = limitMs("withinS")
    private var wasPressed: Boolean? = null
    private var wasBraking: Boolean? = null
    private var liftAt: Long? = null

    override fun step(m: Moment, recent: Recent): Finding? {
        val pedal = m.pedal
        val brake = m.brake
        if (pedal == null || brake == null) { forget(); return null }
        val pressed = pedal > pedalPct
        if (pressed) liftAt = null else if (wasPressed == true) liftAt = m.tMs
        wasPressed = pressed
        val braked = brake && wasBraking == false
        wasBraking = brake
        if (!braked) return null
        chances++
        val lift = liftAt
        liftAt = null
        return if (lift != null && m.tMs - lift <= withinMs) finding(m) else null
    }

    private fun forget() {
        wasPressed = null
        wasBraking = null
        liftAt = null
    }

    override fun reset() {
        super.reset()
        forget()
    }
}

/**
 * Rule 8, from road speed alone: slowing faster than `decelMs2` (m/s²), measured over `overS`. A
 * chance is each slowing episode: speed falls 10 km/h or more from a peak above 15 km/h. The
 * episode ends when speed rises 3 km/h from its lowest, or the car stands. At most one finding per
 * episode.
 */
class HardBraking(rule: Rule) : Detector(rule) {
    private val decelLimit = limit("decelMs2")
    private val overMs = limitMs("overS")
    private var peak: Float? = null
    private var low = 0f
    private var slowing = false
    private var told = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh ?: run { forget(); return null }
        val top = peak
        if (top == null) { peak = kmh; low = kmh; return null }
        low = minOf(low, kmh)
        if (kmh >= low + RISE_KMH || kmh < STANDING_KMH) {
            // a new rise, or standing: look for the next peak from here
            slowing = false
            peak = kmh
            low = kmh
            return null
        }
        if (kmh > top) { peak = kmh; return null }
        if (!slowing && top > PEAK_KMH && top - kmh >= DROP_KMH) {
            slowing = true
            told = false
            chances++
        }
        if (!slowing || told) return null
        val before = recent.at(m.tMs - overMs) ?: return null
        val beforeKmh = before.kmh ?: return null
        val decel = (beforeKmh - kmh) / 3.6f / ((m.tMs - before.tMs) / 1_000f)
        if (decel <= decelLimit) return null
        told = true
        return finding(m)
    }

    private fun forget() {
        peak = null
        slowing = false
    }

    override fun reset() {
        super.reset()
        forget()
        told = false
    }

    private companion object {
        const val PEAK_KMH = 15f
        const val DROP_KMH = 10f
        const val RISE_KMH = 3f
    }
}

/**
 * Rule 9: an upshift (clutch pressed over 10 km/h while speed rose over the last 2 s) where,
 * within `withinS` after the clutch comes up, rpm moves more than `rpmJump` from where it was, or
 * the jolt passes its limit. With no motion, rpm only. A chance is each upshift.
 */
class RoughShift(rule: Rule) : Detector(rule) {
    private val rpmJump = limit("rpmJump")
    private val withinMs = limitMs("withinS")
    private val joltLimit = limit("jolt")
    private val upshiftRpms = mutableListOf<Float>()
    private var wasDown: Boolean? = null
    private var inUpshift = false
    private var releasedAt: Long? = null
    private var releaseRpm = 0f

    override val evidence: Map<String, Float>
        get() {
            val sorted = upshiftRpms.sorted()
            val n = sorted.size
            if (n == 0) return mapOf("upshifts" to 0f)
            val median = if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2
            return mapOf("upshifts" to n.toFloat(), "medianUpshiftRpm" to median)
        }

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        val clutch = m.clutch
        if (rpm == null || kmh == null || clutch == null) { forget(); return null }
        if (clutch && wasDown == false) {
            releasedAt = null
            val earlier = recent.at(m.tMs - RISING_MS)?.kmh
            inUpshift = kmh > UPSHIFT_KMH && earlier != null && kmh > earlier
            if (inUpshift) { chances++; upshiftRpms += rpm }
        }
        if (!clutch && wasDown == true && inUpshift) {
            inUpshift = false
            releasedAt = m.tMs
            releaseRpm = rpm
        }
        wasDown = clutch
        val at = releasedAt ?: return null
        if (m.tMs - at > withinMs) { releasedAt = null; return null }
        val jolt = m.jolt
        if (abs(rpm - releaseRpm) <= rpmJump && (jolt == null || abs(jolt) <= joltLimit)) return null
        releasedAt = null
        return finding(m)
    }

    private fun forget() {
        wasDown = null
        inUpshift = false
        releasedAt = null
    }

    override fun reset() {
        super.reset()
        forget()
        upshiftRpms.clear()
    }

    private companion object {
        const val UPSHIFT_KMH = 10f
        const val RISING_MS = 2_000L
    }
}
