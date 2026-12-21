package dev.cardiag.coach

/** A rule noticed once, at [tMs]. */
data class Finding(val ruleId: String, val tMs: Long)

/**
 * Watches the moments for one rule. [chances] counts the times the habit could have shown, and
 * [found] the times it did. Each detector reads its figures from [Rule.limits], and returns null
 * while any signal it needs is unknown. Time comes only from [Moment.tMs].
 */
abstract class Detector(val rule: Rule) {
    var chances: Int = 0
        protected set
    var found: Int = 0
        protected set

    /** Figures for the summary, if the rule has any. */
    open val evidence: Map<String, Float> get() = emptyMap()

    /** Called once per moment, after the moment has been added to [recent]. */
    abstract fun step(m: Moment, recent: Recent): Finding?

    /** Clears everything, for a new drive. */
    open fun reset() {
        chances = 0
        found = 0
    }

    protected fun limit(key: String): Float = rule.limits[key] ?: error("rule ${rule.id} has no limit $key")

    /** A limit in seconds, as ms. */
    protected fun limitMs(key: String): Long = (limit(key) * 1_000).toLong()

    protected fun finding(m: Moment): Finding {
        found++
        return Finding(rule.id, m.tMs)
    }
}

/** The moments of the last [spanMs], oldest first. */
class Recent(private val spanMs: Long = 10_000) {
    private val ring = ArrayDeque<Moment>()

    /** When the car began standing (under 1 km/h), or null if it is not standing. */
    var standingSinceMs: Long? = null
        private set

    fun add(m: Moment) {
        ring.addLast(m)
        while (ring.first().tMs < m.tMs - spanMs) ring.removeFirst()
        val kmh = m.kmh
        standingSinceMs = if (kmh == null || kmh >= STANDING_KMH) null else standingSinceMs ?: m.tMs
    }

    /** The newest moment at or before [tMs], or null if none is kept. */
    fun at(tMs: Long): Moment? {
        var lo = 0
        var hi = ring.size - 1
        var best: Moment? = null
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (ring[mid].tMs <= tMs) { best = ring[mid]; lo = mid + 1 } else hi = mid - 1
        }
        return best
    }

    fun minKmh(sinceMs: Long): Float? = since(sinceMs).minOrNull()

    fun maxKmh(sinceMs: Long): Float? = since(sinceMs).maxOrNull()

    private fun since(sinceMs: Long) = ring.asReversed().asSequence().takeWhile { it.tMs >= sinceMs }.mapNotNull { it.kmh }
}

/** The detector for [rule]. A rule with no code here fails loudly. */
fun detectorFor(rule: Rule): Detector = when (rule.id) {
    "clutch-waiting" -> ClutchWaiting(rule)
    "riding-clutch" -> RidingClutch(rule)
    "slipping-clutch" -> SlippingClutch(rule)
    "early-clutch" -> EarlyClutch(rule)
    "straining" -> Straining(rule)
    "cold-revs" -> ColdRevs(rule)
    "long-idle" -> LongIdle(rule)
    "accel-then-brake" -> AccelThenBrake(rule)
    "hard-braking" -> HardBraking(rule)
    "rough-shift" -> RoughShift(rule)
    else -> throw IllegalArgumentException("no detector for rule ${rule.id}")
}

/** Under this the car is standing. */
internal const val STANDING_KMH = 1f

/** Over this the car was moving, for telling a stop. */
internal const val MOVING_KMH = 5f

/** Standing this long after moving is a stop. */
internal const val STOP_MS = 2_000L

/** At or over this the engine is running. */
internal const val RUNNING_RPM = 400f

/** Tells when the car comes to a stop: standing for 2 s or more after moving over 5 km/h. */
internal class Stops {
    private var moved = false

    /** When the car began standing, or null if it is not standing. */
    var standingSinceMs: Long? = null
        private set

    /** True from the moment a stop is decided until the car moves again. */
    var stopped = false
        private set

    /** True at the one moment a stop is decided. */
    fun hear(tMs: Long, kmh: Float): Boolean {
        if (kmh >= STANDING_KMH) {
            standingSinceMs = null
            stopped = false
            if (kmh > MOVING_KMH) moved = true
            return false
        }
        val since = standingSinceMs ?: tMs.also { standingSinceMs = it }
        if (stopped || !moved || tMs - since < STOP_MS) return false
        stopped = true
        moved = false
        return true
    }

    fun reset() {
        moved = false
        standingSinceMs = null
        stopped = false
    }
}

/** Opens one chance at the start of each [everyMs] spent in some state. */
internal class ChanceClock(private val everyMs: Long) {
    private var spentMs = 0L
    private var nextMs = 0L
    private var lastMs: Long? = null

    /** Called on every moment. True when a new chance opens. */
    fun tick(tMs: Long, inState: Boolean): Boolean {
        val gap = lastMs?.let { minOf(tMs - it, MAX_GAP_MS) } ?: 0L
        lastMs = tMs
        if (!inState) return false
        spentMs += gap
        if (spentMs < nextMs) return false
        nextMs = spentMs + everyMs
        return true
    }

    /** After a gap in the signals, the time across it is not counted. */
    fun lose() { lastMs = null }

    fun reset() {
        spentMs = 0L
        nextMs = 0L
        lastMs = null
    }

    private companion object {
        const val MAX_GAP_MS = 1_000L
    }
}
