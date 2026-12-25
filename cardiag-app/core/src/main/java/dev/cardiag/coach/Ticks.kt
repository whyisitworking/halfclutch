package dev.cardiag.coach

import dev.cardiag.live.CarMoment
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The drive as ten rows of numbers a second, the way the coach was taught to see it (poc/coach/live.py's `hold`, which
 * must work them out in the same way). A row is made as soon as the first message after its time has come, so nothing in
 * it is from later. Not thread-safe, but for [motion].
 */
internal class Ticks(private val row: (Int) -> Unit) {
    var size = 0
        private set
    /** The time of row 0. */
    var startMs = 0L
        private set
    private var room = 4_096
    /** km/h, the mean of the last half second. */
    var speed = DoubleArray(room); private set
    var rpm = DoubleArray(room); private set
    /** Percent. */
    var pedal = DoubleArray(room); private set
    var clutch = BooleanArray(room); private set
    var brake = BooleanArray(room); private set
    /** m/s², over the last second. */
    var accel = DoubleArray(room); private set
    /** How hard the road shakes the car up and down, m/s². */
    var bump = DoubleArray(room); private set
    /** How hard the car turns, m/s². */
    var turn = DoubleArray(room); private set

    /** The next time to look at the speed; -1 before the first message. */
    private var next = -1L
    private val speeds = DoubleArray(25)
    private var speedAt = 0
    private var speedSum = 0.0
    private var kmh = 0.0
    private var nowRpm = 0.0
    private var nowPedal = 0.0
    private var nowClutch = false
    private var nowBrake = false
    private var heardAt = 0L

    private class Felt(val tMs: Long, val bump: Double, val yaw: Double)
    private val felt = ArrayDeque<Felt>()
    private var feels: Felt? = null
    private val gravity = DoubleArray(3)
    private var settled = false

    /** Whether a message at [tMs] goes on with the same rows; after a silence they start over. */
    fun goesOn(tMs: Long) = next < 0 || tMs - heardAt <= SILENCE_MS

    fun clear() {
        size = 0
        next = -1
    }

    /** The car's values at one engine message. One that is not known stays as it was; nothing begins before all are. */
    fun heard(m: CarMoment) {
        if (next < 0) {
            val first = m.kmh?.toDouble() ?: return
            if (m.rpm == null || m.pedal == null || m.clutch == null || m.brake == null) return
            next = up(m.tMs, SAMPLE_MS)
            startMs = up(m.tMs, 5 * TICK_MS) // the steady stretches are looked for from every fifth row
            speeds.fill(first)
            speedSum = first * speeds.size
        }
        while (next < m.tMs) {
            speedSum += kmh - speeds[speedAt]
            speeds[speedAt] = kmh
            speedAt = (speedAt + 1) % speeds.size
            if (next % TICK_MS == 0L && next >= startMs) add(next)
            next += SAMPLE_MS
        }
        m.kmh?.let { kmh = it.toDouble() }
        m.rpm?.let { nowRpm = it.toDouble() }
        m.pedal?.let { nowPedal = it.toDouble() }
        m.clutch?.let { nowClutch = it }
        m.brake?.let { nowBrake = it }
        heardAt = m.tMs
    }

    /** One averaged reading of the phone's sensors, in the order of time. May come from another thread. */
    fun motion(tMs: Long, ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float) = synchronized(felt) {
        val a = doubleArrayOf(ax.toDouble(), ay.toDouble(), az.toDouble())
        if (settled) for (i in 0..2) gravity[i] += GRAVITY * (a[i] - gravity[i]) else { a.copyInto(gravity); settled = true }
        val g = sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2])
        if (g < 1e-3) return@synchronized
        val along = (a[0] * gravity[0] + a[1] * gravity[1] + a[2] * gravity[2]) / g
        val yaw = (gx * gravity[0] + gy * gravity[1] + gz * gravity[2]) / g
        felt.addLast(Felt(tMs, abs(along - g), abs(yaw)))
        // nobody takes them while the car is silent
        if (felt.size > MOST_FELT) felt.removeFirst()
        Unit
    }

    private fun add(tMs: Long) {
        if (size == room) grow()
        val i = size++
        speed[i] = speedSum / speeds.size
        rpm[i] = nowRpm
        pedal[i] = nowPedal
        clutch[i] = nowClutch
        brake[i] = nowBrake
        accel[i] = if (i >= 10) (speed[i] - speed[i - 10]) / 3.6 else 0.0
        synchronized(felt) { while (felt.isNotEmpty() && felt.first().tMs <= tMs) feels = felt.removeFirst() }
        bump[i] = feels?.bump ?: 0.0
        turn[i] = (feels?.yaw ?: 0.0) * speed[i] / 3.6
        row(i)
    }

    private fun grow() {
        room *= 2
        speed = speed.copyOf(room); rpm = rpm.copyOf(room); pedal = pedal.copyOf(room); accel = accel.copyOf(room)
        bump = bump.copyOf(room); turn = turn.copyOf(room); clutch = clutch.copyOf(room); brake = brake.copyOf(room)
    }

    /** The gear from engine speed for each km/h over the rows from [from] until [to], or 0 if it cannot be told. */
    fun gear(from: Int, to: Int): Int {
        val ratios = (from.coerceAtLeast(0) until to.coerceAtMost(size)).filter { speed[it] > 7 && !clutch[it] }.map { rpm[it] / speed[it] }.sorted()
        if (ratios.size < 2) return 0
        val half = ratios.size / 2
        val r = if (ratios.size % 2 == 1) ratios[half] else (ratios[half - 1] + ratios[half]) / 2
        return 1 + GEARS.indexOfFirst { r > it.first && r < it.second }
    }

    companion object {
        const val TICK_MS = 100L
        private const val SAMPLE_MS = 20L
        private const val SILENCE_MS = 2_000L
        private const val GRAVITY = .03
        private const val MOST_FELT = 100
        private val GEARS = listOf(95.0 to 160.0, 57.0 to 84.0, 34.0 to 45.0, 24.0 to 31.0)
        /** Engine speed for each km/h in the gears from the first. */
        private val PER_KMH = doubleArrayOf(126.0, 68.0, 39.0, 27.5)
        fun perKmh(gear: Int): Double? = PER_KMH.getOrNull(gear - 1)
        private fun up(tMs: Long, step: Long) = (tMs + step - 1) / step * step
    }
}
