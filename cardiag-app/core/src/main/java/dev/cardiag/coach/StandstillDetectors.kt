package dev.cardiag.coach

/**
 * How the car came to a stop from `fromKmh` or more: the speed it lost in its last second, and the hardest jolt in the
 * second after. Judged when the stop is decided ([Stops]). A chance is each such stop.
 */
abstract class LastMetre(rule: Rule) : Detector(rule) {
    private val fromKmh = limit("fromKmh")
    private val stops = Stops()
    private var peak = 0f
    private var lost: Float? = null
    private var jolt: Float? = null

    /** Whether this stop is one to notice; [jolt] is null if the phone's motion is not known. */
    protected abstract fun judge(lostKmh: Float, jolt: Float?): Boolean

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh ?: run { forget(); return null }
        val stop = stops.hear(m.tMs, kmh)
        val standAt = stops.standingSinceMs
        if (standAt == null) { peak = maxOf(peak, kmh); return null }
        if (standAt == m.tMs) {
            lost = recent.at(m.tMs - 1_000)?.takeIf { m.tMs - it.tMs < 2 * MAX_GAP_MS }?.kmh?.minus(kmh)
            jolt = null
        }
        if (m.tMs - standAt <= 1_000) m.jolt?.let { jolt = maxOf(jolt ?: 0f, it) }
        if (!stop) return null
        val fast = peak >= fromKmh
        peak = 0f
        val drop = lost ?: return null
        return if (fast) decided(m, judge(drop, jolt)) else null
    }

    override fun forget() {
        stops.reset()
        peak = 0f
        lost = null
    }
}

/** Praise: a stop that loses `softKmh` or less in its last second and ends with a jolt of `softJolt` or less. */
class SoftStop(rule: Rule) : LastMetre(rule) {
    private val softKmh = limit("softKmh")
    private val softJolt = limit("softJolt")

    override fun judge(lostKmh: Float, jolt: Float?) = lostKmh <= softKmh && jolt != null && jolt <= softJolt
}

/** A stop that loses `jerkKmh` or more in its last second, or ends with a jolt of `jerkJolt` or more. */
class JerkyStop(rule: Rule) : LastMetre(rule) {
    private val jerkKmh = limit("jerkKmh")
    private val jerkJolt = limit("jerkJolt")

    override fun judge(lostKmh: Float, jolt: Float?) = lostKmh >= jerkKmh || jolt != null && jolt >= jerkJolt
}

/**
 * How long the car took from a stop to `toKmh`. One that slows by `dropKmh` on the way, as in creeping traffic, or needs
 * more than `slowestS` is no pull-away, and no chance.
 */
abstract class PullAway(rule: Rule) : Detector(rule) {
    private val toKmh = limit("toKmh")
    private val slowestMs = limitMs("slowestS")
    private val dropKmh = limit("dropKmh")
    private var stoodAt: Long? = null
    private var leftAt: Long? = null
    private var peak = 0f

    protected abstract fun judge(tookMs: Long): Boolean

    override fun step(m: Moment, recent: Recent): Finding? {
        val kmh = m.kmh ?: run { forget(); return null }
        if (kmh < STANDING_KMH) {
            if (stoodAt == null) stoodAt = m.tMs
            leftAt = null
            return null
        }
        stoodAt?.let { if (m.tMs - it >= STOP_MS) { leftAt = m.tMs; peak = kmh } }
        stoodAt = null
        val left = leftAt ?: return null
        peak = maxOf(peak, kmh)
        if (peak - kmh >= dropKmh || m.tMs - left > slowestMs) { leftAt = null; return null }
        if (kmh < toKmh) return null
        leftAt = null
        return decided(m, judge(m.tMs - left))
    }

    override fun forget() {
        stoodAt = null
        leftAt = null
    }
}

/** Praise: a pull-away that took `gentleS` or more. */
class GentleStart(rule: Rule) : PullAway(rule) {
    private val gentleMs = limitMs("gentleS")

    override fun judge(tookMs: Long) = tookMs >= gentleMs
}

/** A pull-away that took `quickS` or less. */
class QuickStart(rule: Rule) : PullAway(rule) {
    private val quickMs = limitMs("quickS")

    override fun judge(tookMs: Long) = tookMs <= quickMs
}

/**
 * The engine idles for `idleS` with coolant under `belowC` before the car has moved at all this drive. After it has
 * moved, a stop is [LongIdle]'s, so the two never speak about one wait. A chance is each such wait of `chanceS` or more.
 */
class ColdIdle(rule: Rule) : Detector(rule) {
    private val idleMs = limitMs("idleS")
    private val chanceMs = limitMs("chanceS")
    private val belowC = limit("belowC")
    private val idle = Hold()
    private var moved = false
    private var counted = false

    override fun step(m: Moment, recent: Recent): Finding? {
        val rpm = m.rpm
        val kmh = m.kmh
        val coolant = m.coolant
        if (kmh != null && kmh >= STANDING_KMH) { moved = true; closeChance() }
        if (moved) return null
        if (rpm == null || kmh == null || coolant == null) { forget(); return null }
        val idled = idle.track(m.tMs, rpm >= RUNNING_RPM && coolant < belowC) ?: return null
        if (!counted && idled >= chanceMs) { counted = true; openChance() }
        return if (idle.claim(idled, idleMs)) finding(m) else null
    }

    override fun forget() = idle.clear()

    override fun reset() {
        super.reset()
        idle.reset()
        moved = false
        counted = false
    }
}

/**
 * Reminder: the car stops after the engine worked at `effort` or more for `workS`. Easier driving in between counts back
 * at `restShare` of its time, since the turbo cools then. A chance is each stop.
 */
class TurboRest(rule: Rule) : Detector(rule) {
    private val effortLimit = limit("effort")
    private val workMs = limit("workS") * 1_000
    private val restShare = limit("restShare")
    private val stops = Stops()
    private var worked = 0f
    private var lastAt: Long? = null

    override fun step(m: Moment, recent: Recent): Finding? {
        val effort = m.effort
        val kmh = m.kmh
        if (effort == null || kmh == null) { forget(); return null }
        val spent = lastAt?.let { minOf(m.tMs - it, MAX_GAP_MS) } ?: 0L
        lastAt = m.tMs
        worked = if (effort >= effortLimit) worked + spent else maxOf(0f, worked - restShare * spent)
        if (!stops.hear(m.tMs, kmh)) return null
        val hot = worked >= workMs
        if (hot) worked = 0f
        return decided(m, hot)
    }

    override fun forget() {
        stops.reset()
        worked = 0f
        lastAt = null
    }
}
