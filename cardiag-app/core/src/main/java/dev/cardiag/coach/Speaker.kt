package dev.cardiag.coach

/** How much the coach may say aloud. */
enum class Level { SILENT, RARE, OFTEN }

enum class Why { HABIT, AFTER, PRAISE }

/** Something the coach may say now. [findingMs] is when its finding was made. */
data class Utterance(val ruleId: String, val text: String, val why: Why, val findingMs: Long)

/**
 * Decides when the coach may speak. It only decides: the caller plays the sound, then calls
 * [spoken]. Call [found] and [clean] as the detectors' chances close, and [next] on every moment, after
 * the moment is in `recent`. One drive's state lives here; [reset] starts a new drive.
 *
 * While [lesson] returns a set of rule ids, the speaker teaches those rules: only their findings
 * are spoken, all like habits, a minute apart, and a clean chance earns praise. After three clean
 * chances in a row the lesson fades: no more praise, and a mistake is spoken only five minutes
 * after the last thing said. The fade lasts until such a mistake
 * is spoken. [level] only matters as `SILENT`. Outside a lesson, lesson-only rules are never spoken.
 */
class Speaker(
    rules: List<Rule>,
    private val level: () -> Level,
    private val pick: (List<String>) -> String = { it.first() },
    private val lesson: () -> Set<String>? = { null },
) {
    private val rules = rules.associateBy { it.id }
    private val ring = ArrayDeque<Moment>()
    private val habits = LinkedHashMap<String, Long>()
    private val afters = LinkedHashMap<String, Long>()
    private val habitSaid = mutableMapOf<String, Long>()
    private val afterSaid = mutableSetOf<String>()
    private val praised = mutableSetOf<String>()
    private val clean = mutableMapOf<String, Int>()
    private val lessonPraise = LinkedHashMap<String, Long>()
    private var run = 0
    private var faded = false
    private val log = mutableListOf<Pair<Utterance, Long>>()
    private var lastSaidMs: Long? = null
    private var inFlight: Utterance? = null
    private var inFlightMs = 0L

    val said: List<Pair<Utterance, Long>> get() = log

    fun found(f: Finding) {
        val rule = rules[f.ruleId] ?: return
        // a finding breaks the run of clean chances, whether or not it is spoken now
        clean[f.ruleId] = 0
        val set = lesson()
        if (if (set == null) rule.lessonOnly else f.ruleId !in set) return
        if (set != null || rule.kind == Kind.SPOKEN) {
            habits[f.ruleId] = f.tMs
            run = 0
            lessonPraise.clear()
        } else if (f.ruleId !in afterSaid) {
            afters.putIfAbsent(f.ruleId, f.tMs)
        }
    }

    /**
     * A chance for the habit to show closed clean: its window passed with no finding (a chance that had one is told
     * through [found] alone). Clean chances after a spoken habit earn praise.
     */
    fun clean(ruleId: String) {
        clean[ruleId] = (clean[ruleId] ?: 0) + 1
        val set = lesson() ?: return
        if (ruleId !in set) return
        run++
        if (run >= FADE_AFTER_CLEAN) {
            faded = true
            lessonPraise.clear()
        }
        if (!faded && rules.getValue(ruleId).praise.isNotEmpty()) lessonPraise[ruleId] = ring.lastOrNull()?.tMs ?: 0L
    }

    fun next(m: Moment, recent: Recent, listening: Boolean): Utterance? {
        ring.addLast(m)
        while (ring.first().tMs < m.tMs - RING_MS) ring.removeFirst()
        if (habits.isNotEmpty()) habits.values.removeAll { m.tMs - it > HABIT_LIFE_MS }
        if (lessonPraise.isNotEmpty()) lessonPraise.values.removeAll { m.tMs - it > HABIT_LIFE_MS }

        val now = m.tMs
        if (inFlight != null) {
            if (now - inFlightMs < IN_FLIGHT_MS) return null
            inFlight = null
        }
        val set = lesson()
        val mode = if (set != null && level() != Level.SILENT) Level.OFTEN else level()
        if (mode == Level.SILENT || listening) return null
        val last = lastSaidMs
        val gap = when {
            set == null -> if (mode == Level.RARE) RARE_GAP_MS else OFTEN_GAP_MS
            faded -> FADED_GAP_MS
            else -> LESSON_GAP_MS
        }
        if (last != null && now - last < gap) return null

        val u = (if (habits.isNotEmpty() && quiet(m)) habit(mode, now, set != null) else null)
            ?: (if (set != null) lessonPraise(m, recent) else null)
            ?: (if (set == null && standstill(m, recent)) afterOrPraise(mode) else null)
            ?: return null
        inFlight = u
        inFlightMs = now
        return u
    }

    /** The caller has said [u], at [atMs]. */
    fun spoken(u: Utterance, atMs: Long) {
        if (u == inFlight) inFlight = null
        lastSaidMs = atMs
        when (u.why) {
            Why.HABIT -> {
                habits.remove(u.ruleId)
                habitSaid[u.ruleId] = atMs
                clean[u.ruleId] = 0
                faded = false
            }
            Why.AFTER -> {
                afters.remove(u.ruleId)
                afterSaid += u.ruleId
            }
            Why.PRAISE -> {
                praised += u.ruleId
                lessonPraise.remove(u.ruleId)
            }
        }
        log += u to atMs
    }

    /** The caller stopped [u] before it was said: it frees the voice, and counts as not said. */
    fun dropped(u: Utterance) {
        if (u == inFlight) inFlight = null
    }

    /** The lesson was stopped mid-drive: what it queued is not said. */
    fun leaveLesson() {
        habits.clear()
        lessonPraise.clear()
    }

    fun reset() {
        ring.clear()
        habits.clear()
        afters.clear()
        habitSaid.clear()
        afterSaid.clear()
        praised.clear()
        clean.clear()
        lessonPraise.clear()
        run = 0
        faded = false
        log.clear()
        lastSaidMs = null
        inFlight = null
    }

    private fun habit(mode: Level, now: Long, teaching: Boolean): Utterance? {
        for ((id, at) in habits) {
            val rule = rules.getValue(id)
            if (rule.phrases.isEmpty()) continue
            val before = habitSaid[id]
            if (before != null && (mode == Level.RARE || !teaching && now - before < HABIT_REPEAT_MS)) continue
            return Utterance(id, pick(rule.phrases), Why.HABIT, at)
        }
        return null
    }

    private fun afterOrPraise(mode: Level): Utterance? {
        if (mode != Level.OFTEN) return null
        for ((id, at) in afters) {
            val rule = rules.getValue(id)
            if (rule.phrases.isNotEmpty()) return Utterance(id, pick(rule.phrases), Why.AFTER, at)
        }
        for ((id, at) in habitSaid) {
            val rule = rules.getValue(id)
            if (id in praised || rule.praise.isEmpty() || (clean[id] ?: 0) < PRAISE_AFTER_CHANCES) continue
            return Utterance(id, pick(rule.praise), Why.PRAISE, at)
        }
        return null
    }

    /** Praise queued by clean chances in a lesson, said when quiet or at a standstill. */
    private fun lessonPraise(m: Moment, recent: Recent): Utterance? {
        if (lessonPraise.isEmpty() || !(quiet(m) || standstill(m, recent))) return null
        val id = lessonPraise.keys.first()
        return Utterance(id, pick(rules.getValue(id).praise), Why.PRAISE, m.tMs)
    }

    /** Steady for 3 s or more, brake off, clutch up, straight, easy on the engine. */
    private fun quiet(m: Moment): Boolean {
        if (m.turning == true || (m.effort ?: 0f) >= QUIET_EFFORT) return false
        if (ring.first().tMs > m.tMs - STEADY_MS) return false
        // plain loops: this runs on every moment, so it makes no lists
        var lowKmh = Float.MAX_VALUE
        var highKmh = -Float.MAX_VALUE
        var lowPedal = Float.MAX_VALUE
        var highPedal = -Float.MAX_VALUE
        for (i in 0 until ring.size) {
            val r = ring[i]
            if (r.brake == true || r.clutch == true) return false
            val kmh = r.kmh ?: return false
            lowKmh = minOf(lowKmh, kmh)
            highKmh = maxOf(highKmh, kmh)
            r.pedal?.let { lowPedal = minOf(lowPedal, it); highPedal = maxOf(highPedal, it) }
        }
        if (lowKmh <= STANDING_KMH || highKmh - lowKmh > STEADY_KMH) return false
        if (highPedal >= lowPedal && highPedal - lowPedal > STEADY_PEDAL) return false
        return true
    }

    /** Stopped for 2 s or more, brake off, and the clutch up unless fully still. */
    private fun standstill(m: Moment, recent: Recent): Boolean {
        val since = recent.standingSinceMs ?: return false
        return m.tMs - since >= STOP_MS && m.brake != true && (m.clutch != true || m.kmh == 0f)
    }

    private companion object {
        const val RING_MS = 3_500L
        const val STEADY_MS = 3_000L
        const val STEADY_KMH = 3f
        const val STEADY_PEDAL = 15f
        const val QUIET_EFFORT = 0.6f
        const val HABIT_LIFE_MS = 30_000L
        const val IN_FLIGHT_MS = 30_000L
        const val RARE_GAP_MS = 10 * 60_000L
        const val OFTEN_GAP_MS = 60_000L
        const val HABIT_REPEAT_MS = 2 * 60_000L
        const val PRAISE_AFTER_CHANCES = 3
        const val LESSON_GAP_MS = 60_000L
        const val FADED_GAP_MS = 5 * 60_000L
        const val FADE_AFTER_CLEAN = 3
    }
}
