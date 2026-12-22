package dev.cardiag.coach

/** A rule noticed once, at [tMs], during the events of [marks]. [habit] fills `{habit}` in the rule's phrases. */
data class Finding(val ruleId: String, val tMs: Long, val habit: String? = null, val marks: Marks = Marks())

/**
 * Watches the moments for one rule. [chances] counts the times the habit could have shown, and
 * [found] the times it did. Each detector reads its figures from [Rule.limits], and returns null
 * while any signal it needs is unknown. Time comes only from [Moment.tMs].
 *
 * A chance opens ([openChance]) and later closes: on its finding, or clean when its window passes with none
 * ([closeChance]), which [clean] counts. Many chances open before their finding can come (a press is a chance, and
 * its jab comes a moment later), so only a closed chance says whether it was clean. A chance whose signals were lost
 * ([dropChance]) closes neither way.
 */
abstract class Detector(val rule: Rule) {
    var chances: Int = 0
        protected set
    var found: Int = 0
        protected set
    /** Chances that closed with no finding. */
    var clean: Int = 0
        private set
    /** Of the [clean] ones, those in which the driver did it right, not merely had no occasion to do it wrong. */
    var shown: Int = 0
        private set
    private var open = false

    /** Figures for the summary, if the rule has any. */
    open val evidence: Map<String, Float> get() = emptyMap()

    /** Called once per moment, after the moment has been added to [recent]. */
    abstract fun step(m: Moment, recent: Recent): Finding?

    /** Another detector, [d], closed a chance at [atMs]: with a finding, or [clean]. Told before this one's step if [d] comes earlier in the rules. */
    open fun other(d: Detector, clean: Boolean, atMs: Long) {}

    /** Clears everything, for a new drive. Detectors with more state than [forget] clears add to it. */
    open fun reset() {
        chances = 0
        found = 0
        clean = 0
        shown = 0
        open = false
        forget()
    }

    /** A signal is lost: the state that needs an unbroken run of moments is dropped. */
    protected open fun forget() {}

    protected fun limit(key: String): Float = rule.limits[key] ?: error("rule ${rule.id} has no limit $key")

    /** A limit in seconds, as ms. */
    protected fun limitMs(key: String): Long = (limit(key) * 1_000).toLong()

    /** A chance opens. One still open closes clean first. */
    protected fun openChance() {
        closeChance()
        chances++
        open = true
    }

    /** The open chance, if any, closes with no finding; [shows] if the driver did it right in it. */
    protected fun closeChance(shows: Boolean = true) {
        if (!open) return
        open = false
        clean++
        if (shows) shown++
    }

    /** The open chance, if any, closes neither way: its signals were lost. */
    protected fun dropChance() { open = false }

    /** A finding: it closes the open chance. */
    protected fun finding(m: Moment): Finding {
        found++
        open = false
        return Finding(rule.id, m.tMs)
    }

    /** A chance that opens and closes at once, with a finding or clean, and then as [closeChance] says. */
    protected fun decided(m: Moment, happened: Boolean, shows: Boolean = true): Finding? {
        openChance()
        if (happened) return finding(m)
        closeChance(shows)
        return null
    }
}

/** Steps every detector with [m], already in [recent]: [clean] for each chance that closed clean, with whether it shows the habit done right, [found] for each finding. */
internal inline fun List<Detector>.hear(m: Moment, recent: Recent, clean: (String, Boolean) -> Unit, found: (Finding) -> Unit) {
    for (i in indices) {
        val d = this[i]
        val before = d.clean
        val shown = d.shown
        val f = d.step(m, recent)
        repeat(d.clean - before) {
            clean(d.rule.id, it < d.shown - shown)
            tell(d, clean = true, m.tMs)
        }
        if (f != null) {
            // one that took time to judge has the events it happened in
            found(if (f.marks == Marks()) f.copy(marks = recent.marks) else f)
            tell(d, clean = false, m.tMs)
        }
    }
}

internal fun List<Detector>.tell(d: Detector, clean: Boolean, atMs: Long) {
    for (i in indices) if (this[i] !== d) this[i].other(d, clean, atMs)
}

/** The moments of the last [spanMs], oldest first, and the events they belong to, counted on [from]. */
class Recent(private val spanMs: Long = 10_000, from: Marks = Marks()) {
    private val ring = ArrayDeque<Moment>()
    private val events = Events(from)

    /** The events of the newest moment. */
    val marks get() = events.marks

    /** When the car began standing (under 1 km/h), or null if it is not standing. */
    var standingSinceMs: Long? = null
        private set

    fun add(m: Moment) {
        events.add(m)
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
    "pedal-jab" -> PedalJab(rule)
    "sudden-lift" -> SuddenLift(rule)
    "slowing-on-power" -> SlowingOnPower(rule)
    "cold-effort" -> ColdEffort(rule)
    "good-change" -> GoodChange(rule)
    "late-upshift" -> LateUpshift(rule)
    "early-lift" -> EarlyLift(rule)
    "coasting" -> Coasting(rule)
    "coasting-neutral" -> CoastingNeutral(rule)
    "steady-speed" -> SteadySpeed(rule)
    "restless-pedal" -> RestlessPedal(rule)
    "brake-taps" -> BrakeTaps(rule)
    "soft-stop" -> SoftStop(rule)
    "jerky-stop" -> JerkyStop(rule)
    "gentle-start" -> GentleStart(rule)
    "quick-start" -> QuickStart(rule)
    "cold-idle" -> ColdIdle(rule)
    "turbo-rest" -> TurboRest(rule)
    "fast-bend" -> FastBend(rule)
    "brake-in-bend" -> BrakeInBend(rule)
    "clean-stretch" -> CleanStretch(rule)
    "better-than-last" -> BetterThanLast(rule)
    else -> throw IllegalArgumentException("no detector for rule ${rule.id}")
}

/** Under this the car is standing. */
internal const val STANDING_KMH = 1f

/** Over this the car was moving, for telling a stop. */
internal const val MOVING_KMH = 5f

/** Standing this long after moving is a stop. */
internal const val STOP_MS = 2_000L

/** The most time one moment is counted for; a longer silence is a gap. */
internal const val MAX_GAP_MS = 1_000L

/** The limit over which a rule praises nothing. */
internal const val MOST_KMH = "mostKmh"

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

/** A condition that must hold for a while, and is acted on once. */
internal class Hold {
    private var since: Long? = null
    private var told = false

    /** How long the condition has held at [tMs], or null while it does not. */
    fun track(tMs: Long, on: Boolean): Long? {
        if (!on) { since = null; return null }
        val start = since ?: tMs.also { since = it }
        return tMs - start
    }

    /** True once, when the condition has held for [forMs] and [ready]. */
    fun held(tMs: Long, on: Boolean, forMs: Long, ready: Boolean = true): Boolean {
        return claim(track(tMs, on) ?: return false, forMs, ready)
    }

    /** As [held], for a duration [track] has just given. */
    fun claim(heldMs: Long, forMs: Long, ready: Boolean = true): Boolean {
        if (told || !ready || heldMs < forMs) return false
        told = true
        return true
    }

    /** Allows the next [held] to be true again. */
    fun rearm() { told = false }

    fun clear() { since = null }

    fun reset() {
        since = null
        told = false
    }
}

/** Tells when a switch goes on or off between one moment and the next. */
internal class Edge {
    private var was: Boolean? = null

    /** Records [now]. True if it just went on, false if it just went off, null if no change or no earlier value. */
    fun update(now: Boolean): Boolean? {
        val before = was
        was = now
        return if (before == null || before == now) null else now
    }

    fun clear() { was = null }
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
}
