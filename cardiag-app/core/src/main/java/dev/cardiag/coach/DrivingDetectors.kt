package dev.cardiag.coach

import kotlin.math.abs

/**
 * Rule 7: the brake goes on within `withinS` of the accelerator falling to `pedalPct` or under. A chance is each brake press; it shows
 * the habit mended only on the move, over 5 km/h, with a lift since the press before.
 */
class AccelThenBrake(rule: Rule) : Detector(rule) {
    private val pedalPct = limit("pedalPct")
    private val withinMs = limitMs("withinS")
    private val pressedEdge = Edge()
    private val brakeEdge = Edge()
    private var liftAt: Long? = null

    override fun step(m: Moment, recent: Recent): Finding? {
        val pedal = m.pedal
        val brake = m.brake
        if (pedal == null || brake == null) { forget(); return null }
        val pressed = pedal > pedalPct
        val pressEdge = pressedEdge.update(pressed)
        if (pressed) liftAt = null else if (pressEdge == false) liftAt = m.tMs
        if (brakeEdge.update(brake) != true) return null
        val lift = liftAt
        liftAt = null
        return decided(m, lift != null && m.tMs - lift <= withinMs, shows = lift != null && (m.kmh ?: 0f) > MOVING_KMH)
    }

    override fun forget() {
        pressedEdge.clear()
        brakeEdge.clear()
        liftAt = null
    }
}

/**
 * Rule 8, from road speed alone: slowing faster than `decelMs2` (m/s²), measured over `overS`. A
 * chance is each slowing episode: speed falls `dropKmh` or more from a peak above `peakKmh`. The
 * episode ends when speed rises `riseKmh` from its lowest, or the car stands. At most one finding per
 * episode.
 */
class HardBraking(rule: Rule) : Detector(rule) {
    private val decelLimit = limit("decelMs2")
    private val overMs = limitMs("overS")
    private val peakKmh = limit("peakKmh")
    private val dropKmh = limit("dropKmh")
    private val riseKmh = limit("riseKmh")
    private var peak: Float? = null
    private var low = 0f
    private var slowing = false
    private var told = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh ?: run { forget(); return null }
        val top = peak
        if (top == null) { peak = kmh; low = kmh; return null }
        low = minOf(low, kmh)
        if (kmh >= low + riseKmh || kmh < STANDING_KMH) {
            // a new rise, or standing: look for the next peak from here; the episode's chance closes
            closeChance()
            slowing = false
            peak = kmh
            low = kmh
            return null
        }
        if (kmh > top) { peak = kmh; return null }
        if (!slowing && top > peakKmh && top - kmh >= dropKmh) {
            slowing = true
            told = false
            openChance()
        }
        if (!slowing || told) return null
        val before = recent.at(m.tMs - overMs) ?: return null
        val beforeKmh = before.kmh ?: return null
        val decel = (beforeKmh - kmh) / 3.6f / ((m.tMs - before.tMs) / 1_000f)
        if (decel <= decelLimit) return null
        told = true
        return finding(m)
    }

    override fun forget() {
        dropChance()
        peak = null
        slowing = false
    }

    override fun reset() {
        super.reset()
        told = false
    }
}

/**
 * Rule 9: an upshift (clutch pressed over `upshiftKmh` while speed rose over the last `risingS`) where,
 * within `withinS` after the clutch comes up, rpm moves more than `rpmJump` from where it was, or
 * the jolt passes its limit. With no motion, rpm only. A chance is each upshift.
 */
class RoughShift(rule: Rule) : Detector(rule) {
    private val rpmJump = limit("rpmJump")
    private val withinMs = limitMs("withinS")
    private val joltLimit = limit("jolt")
    private val upshiftKmh = limit("upshiftKmh")
    private val risingMs = limitMs("risingS")
    private val upshiftRpms = mutableListOf<Float>()
    private val down = Edge()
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
        val edge = down.update(clutch)
        if (edge == true) {
            releasedAt = null
            val earlier = recent.at(m.tMs - risingMs)?.kmh
            inUpshift = kmh > upshiftKmh && earlier != null && kmh > earlier
            closeChance(shows = false) // a press before the last release's window passed: that change was not seen to its end
            if (inUpshift) { openChance(); upshiftRpms += rpm }
        }
        if (edge == false && inUpshift) {
            inUpshift = false
            releasedAt = m.tMs
            releaseRpm = rpm
        }
        val at = releasedAt ?: return null
        if (m.tMs - at > withinMs) { releasedAt = null; closeChance(); return null }
        val jolt = m.jolt
        if (abs(rpm - releaseRpm) <= rpmJump && (jolt == null || abs(jolt) <= joltLimit)) return null
        releasedAt = null
        return finding(m)
    }

    override fun forget() {
        dropChance()
        down.clear()
        inUpshift = false
        releasedAt = null
    }

    override fun reset() {
        super.reset()
        upshiftRpms.clear()
    }
}
