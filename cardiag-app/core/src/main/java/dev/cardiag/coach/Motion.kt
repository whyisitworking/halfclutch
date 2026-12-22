package dev.cardiag.coach

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * The phone's motion readings, boiled down to three questions: is the car turning, how fast, and is it being
 * shaken. The phone may lie at any angle, so gravity is found as the slow average of the
 * acceleration, and turning is the spin about that direction. Written by the sensor thread and read
 * by the board thread.
 */
class Motion {
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var firstAt = -1L
    private var lastAt = -1L
    private var yaw = 0f
    private var jolt = 0f
    private var turnRate = 0f

    @Synchronized fun hear(tMs: Long, ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float) {
        // a long silence means the readings begin again, and gravity may have moved
        val fresh = firstAt < 0 || tMs - lastAt > GAP_MS
        val sinceMs = tMs - lastAt
        if (fresh) {
            firstAt = tMs
            this.gx = ax; this.gy = ay; this.gz = az
        } else {
            this.gx += ALPHA * (ax - this.gx)
            this.gy += ALPHA * (ay - this.gy)
            this.gz += ALPHA * (az - this.gz)
        }
        lastAt = tMs
        val length = sqrt(this.gx * this.gx + this.gy * this.gy + this.gz * this.gz)
        yaw = if (length < 1e-3f) 0f else (gx * this.gx + gy * this.gy + gz * this.gz) / length
        // a single reading of the spin is mostly the road's shaking, so the rate is an average over a moment
        turnRate = if (fresh) yaw else turnRate + (1 - exp(-sinceMs / RATE_MS)) * (yaw - turnRate)
        val dx = ax - this.gx
        val dy = ay - this.gy
        val dz = az - this.gz
        jolt = sqrt(dx * dx + dy * dy + dz * dz)
    }

    /** Null if the phone has not been heard lately, or gravity is still settling. */
    @Synchronized fun turning(tMs: Long): Boolean? = if (ready(tMs)) abs(yaw) > TURNING_RAD_S else null

    /** Null if the phone has not been heard lately, or gravity is still settling. */
    @Synchronized fun jolt(tMs: Long): Float? = if (ready(tMs)) jolt else null

    /** What [turning] and [jolt] say, and how fast the car turns (rad/s, evened out), in one go under one lock; the caller keeps one [Reading] and reuses it. */
    class Reading { var turning: Boolean? = null; var jolt: Float? = null; var turnRate: Float? = null }

    @Synchronized fun read(tMs: Long, into: Reading) {
        val ok = ready(tMs)
        into.turning = if (ok) abs(yaw) > TURNING_RAD_S else null
        into.jolt = if (ok) jolt else null
        into.turnRate = if (ok) turnRate else null
    }

    private fun ready(tMs: Long) = lastAt >= 0 && tMs - lastAt <= GAP_MS && lastAt - firstAt >= SETTLE_MS

    private companion object {
        const val ALPHA = 0.02f
        const val TURNING_RAD_S = 0.15f
        const val RATE_MS = 400f
        const val GAP_MS = 500L
        const val SETTLE_MS = 2_000L
    }
}
