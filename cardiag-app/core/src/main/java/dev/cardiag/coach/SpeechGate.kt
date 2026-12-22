package dev.cardiag.coach

import kotlin.math.abs

/** How much the coach may say aloud. */
enum class Level { SILENT, RARE, OFTEN }

enum class Why { HABIT, AFTER, PRAISE }

/** Something the coach may say now. [findingMs] is when its finding was made. */
data class Utterance(val ruleId: String, val text: String, val why: Why, val findingMs: Long)

/**
 * How a drive is spoken to: which findings and clean chances are worth words, how far apart, and in which words. The
 * [SpeechGate] asks it only when the voice is free and not muted. One policy lives for one drive, or until it is let go.
 */
internal interface SpeechPolicy {
    /** A rule was noticed. The gate has already counted it. */
    fun found(f: Finding)

    /** A chance for [ruleId] closed clean, while the last moment was at [atMs]. The gate has already counted it. */
    fun clean(ruleId: String, atMs: Long)

    /** Time has come to [nowMs]: what is too old to say is dropped. Told on every moment, muted or not. */
    fun age(nowMs: Long)

    /** The least time from one phrase to the next. */
    fun gapMs(): Long

    /** The phrase to say at [m], if any. The voice is free, nothing mutes it, and [gapMs] has passed. */
    fun pick(m: Moment, recent: Recent, gate: SpeechGate): Utterance?

    /** [u] was said at [atMs]. */
    fun spoken(u: Utterance, atMs: Long)
}

/**
 * The one voice's door. It keeps what every way of speaking shares: the phrase being said and the 30 s it may take, the
 * last time anything was said, the last 3.5 s of moments that tell a quiet road or a standstill, muting, the log of what
 * was said, and the tallies that outlive a lesson let go of mid-drive: the clean chances in a row of each rule, the
 * habits said, and the rules praised. What to say comes from its [policy]. It only decides: the caller plays the sound,
 * then calls [done], under the caller's own lock.
 */
internal class SpeechGate {
    var policy: SpeechPolicy = Silent
    /** Not in front, no voice, the coach silent, or the driver being listened to: nothing is said. */
    var muted = false

    private var rules: Map<String, Rule> = emptyMap()
    private val ring = ArrayDeque<Moment>()
    private val cleanRuns = mutableMapOf<String, Int>()
    private val habitSaid = LinkedHashMap<String, Long>()
    private val praisedIds = mutableSetOf<String>()
    private val log = mutableListOf<Pair<Utterance, Long>>()
    private var lastSaidMs: Long? = null
    /** Given out by [next], until said or dropped; it holds the gate shut for at most [IN_FLIGHT_MS]. */
    private var guard: Utterance? = null
    private var guardMs = 0L

    /** The phrase handed to the voice and not yet done; null once done, cut, or a drive begins. */
    var speaking: Utterance? = null
        private set

    /** What was said this drive, and when. */
    val said: List<Pair<Utterance, Long>> get() = log

    /** Starts a drive with [rules], spoken to by [policy]. */
    fun begin(rules: List<Rule>, policy: SpeechPolicy) {
        this.rules = rules.associateBy { it.id }
        this.policy = policy
        ring.clear()
        cleanRuns.clear()
        habitSaid.clear()
        praisedIds.clear()
        log.clear()
        lastSaidMs = null
        guard = null
        speaking = null
    }

    fun found(f: Finding) {
        if (f.ruleId !in rules) return
        // a finding breaks the run of clean chances, whether or not it is spoken now
        cleanRuns[f.ruleId] = 0
        policy.found(f)
    }

    /**
     * A chance for the habit to show closed clean: its window passed with no finding (a chance that had one is told
     * through [found] alone).
     */
    fun clean(ruleId: String) {
        cleanRuns[ruleId] = cleanRun(ruleId) + 1
        policy.clean(ruleId, ring.lastOrNull()?.tMs ?: 0L)
    }

    /** Call on every moment, after it is in [recent]. Returns the phrase to say now, if any; one at a time. */
    fun next(m: Moment, recent: Recent): Utterance? {
        ring.addLast(m)
        while (ring.first().tMs < m.tMs - RING_MS) ring.removeFirst()
        policy.age(m.tMs)
        val now = m.tMs
        if (guard != null) {
            if (now - guardMs < IN_FLIGHT_MS) return null
            guard = null
        }
        if (muted) return null
        val last = lastSaidMs
        if (last != null && now - last < policy.gapMs()) return null
        val u = policy.pick(m, recent, this) ?: return null
        guard = u
        guardMs = now
        speaking = u
        return u
    }

    /** The voice is done with [u], well or not: it counts as said, at [atMs]. False if [u] is no longer the one being said. */
    fun done(u: Utterance, atMs: Long): Boolean {
        if (speaking !== u) return false
        spoken(u, atMs)
        return true
    }

    /** [u] was said at [atMs]. */
    fun spoken(u: Utterance, atMs: Long) {
        if (u == guard) guard = null
        if (u === speaking) speaking = null
        lastSaidMs = atMs
        when (u.why) {
            Why.HABIT -> {
                habitSaid[u.ruleId] = atMs
                cleanRuns[u.ruleId] = 0
            }
            Why.AFTER -> Unit
            Why.PRAISE -> praisedIds += u.ruleId
        }
        policy.spoken(u, atMs)
        log += u to atMs
    }

    /** Stops the phrase being said, if any, and returns it: it frees the voice, and counts as not said. */
    fun cut(): Utterance? {
        val u = speaking ?: return null
        speaking = null
        dropped(u)
        return u
    }

    /** [u] was stopped before it was said: it frees the voice, and counts as not said. */
    fun dropped(u: Utterance) {
        if (u == guard) guard = null
    }

    /** Clean chances of [ruleId] since its last finding or its habit said. */
    fun cleanRun(ruleId: String): Int = cleanRuns[ruleId] ?: 0

    /** The habits said this drive, in the order first said, with when each was last said. */
    val habitsSaid: Map<String, Long> get() = habitSaid

    fun praised(ruleId: String) = ruleId in praisedIds

    /** Steady for 3 s or more, brake off, clutch up, straight, easy on the engine. */
    fun quiet(m: Moment): Boolean {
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
    fun standstill(m: Moment, recent: Recent): Boolean {
        val since = recent.standingSinceMs ?: return false
        return m.tMs - since >= STOP_MS && m.brake != true && (m.clutch != true || m.kmh == 0f)
    }

    /** Before the first drive: says nothing. */
    private object Silent : SpeechPolicy {
        override fun found(f: Finding) = Unit
        override fun clean(ruleId: String, atMs: Long) = Unit
        override fun age(nowMs: Long) = Unit
        override fun gapMs() = 0L
        override fun pick(m: Moment, recent: Recent, gate: SpeechGate): Utterance? = null
        override fun spoken(u: Utterance, atMs: Long) = Unit
    }

    private companion object {
        const val RING_MS = 3_500L
        const val STEADY_MS = 3_000L
        const val STEADY_KMH = 3f
        const val STEADY_PEDAL = 15f
        const val QUIET_EFFORT = 0.6f
        const val IN_FLIGHT_MS = 30_000L
    }
}

/** A queued phrase is dropped after this long unsaid. */
internal const val HABIT_LIFE_MS = 30_000L

/**
 * The coach's own way of speaking, at [level]: a minute apart at Often, ten at Rare (Silent is the gate's muting). It
 * says advice and praise at a quiet moment, and what its rule allows at a standstill too, each only while fresh. The same
 * point waits five minutes and is said `mostADrive` times at most; after that it is only in the summary. When both kinds
 * wait it takes the one not said last, then the point said least, then the newest. A habit once said earns praise after
 * three clean chances, once a drive. Lesson-only rules are never spoken.
 *
 * What was said, and when, is read from the gate's log, so it outlives a lesson let go of mid-drive.
 */
internal class CoachPolicy(rules: List<Rule>, var level: Level, private val pick: (List<String>) -> String = { it.first() }) : SpeechPolicy {
    private val rules = rules.associateBy { it.id }
    /** The newest finding of each rule not yet said. */
    private val waiting = LinkedHashMap<String, Finding>()
    /** When each rule's last clean chance closed, for the praise a habit earns. */
    private val cleanAt = LinkedHashMap<String, Long>()
    /** When a fault was last found, by what it is about, or by its rule. */
    private val faultAt = HashMap<String, Long>()

    /** Something that may be said now: a finding, or with [mended] the praise for a habit once said. */
    private class Choice(val rule: Rule, val finding: Finding, val mended: Boolean) {
        val good = mended || rule.kind == Kind.PRAISE
        fun isIn(u: Utterance) = u.ruleId == rule.id && (u.why == Why.PRAISE) == good
    }

    override fun found(f: Finding) {
        val rule = rules[f.ruleId] ?: return
        if (rule.lessonOnly) return
        if (rule.kind == Kind.PRAISE && spoiled(rule, f.tMs)) return
        if (rule.kind.fault) {
            faultAt[rule.about ?: rule.id] = f.tMs
            faultAt[EVERYTHING] = f.tMs
            waiting.values.removeAll { val w = rules.getValue(it.ruleId); w.kind == Kind.PRAISE && spoiled(w, it.tMs) }
            cleanAt.entries.removeAll { (id, at) -> spoiled(rules.getValue(id), at) }
        }
        if (rule.kind != Kind.REPORT) waiting[f.ruleId] = f
    }

    override fun clean(ruleId: String, atMs: Long) {
        val rule = rules[ruleId] ?: return
        if (rule.kind != Kind.SPOKEN) return
        if (spoiled(rule, atMs)) cleanAt.remove(ruleId) else cleanAt[ruleId] = atMs
    }

    /** A fault about the same thing as [rule] was found close to [atMs]: praise would be about the same event. */
    private fun spoiled(rule: Rule, atMs: Long): Boolean {
        val fault = faultAt[rule.about ?: rule.id] ?: return false
        return abs(atMs - fault) <= SAME_EVENT_MS
    }

    override fun age(nowMs: Long) {
        if (waiting.isNotEmpty()) waiting.values.removeAll { nowMs - it.tMs > life(rules.getValue(it.ruleId).kind) }
        if (cleanAt.isNotEmpty()) cleanAt.values.removeAll { nowMs - it > PRAISE_LIFE_MS }
    }

    private fun life(kind: Kind) = when (kind) {
        Kind.PRAISE -> PRAISE_LIFE_MS
        Kind.AFTER -> AFTER_LIFE_MS
        else -> HABIT_LIFE_MS
    }

    override fun gapMs() = if (level == Level.RARE) RARE_GAP_MS else OFTEN_GAP_MS

    override fun pick(m: Moment, recent: Recent, gate: SpeechGate): Utterance? {
        if (waiting.isEmpty() && cleanAt.isEmpty()) return null
        val quiet = gate.quiet(m)
        if (!quiet && !gate.standstill(m, recent)) return null
        val choices = (waiting.values.map { Choice(rules.getValue(it.ruleId), it, mended = false) } + mended(gate))
            .filter { (quiet || it.rule.atStop) && allowed(it, m.tMs, gate.said) }
        val turn = gate.said.lastOrNull()?.first?.why != Why.PRAISE
        val c = choices.filter { it.good == turn }.ifEmpty { choices }
            .minWithOrNull(compareBy<Choice> { c -> gate.said.count { c.isIn(it.first) } }.thenByDescending { it.finding.tMs }) ?: return null
        return Utterance(c.rule.id, words(c, gate.said), why(c), c.finding.tMs)
    }

    /** The praise earned by habits once said, with three clean chances in a row since. */
    private fun mended(gate: SpeechGate) = cleanAt.mapNotNull { (id, at) ->
        val rule = rules.getValue(id)
        if (id !in gate.habitsSaid || gate.praised(id) || rule.praise.isEmpty() || gate.cleanRun(id) < PRAISE_AFTER_CHANCES) null
        else Choice(rule, Finding(id, at), mended = true)
    }

    private fun allowed(c: Choice, now: Long, said: List<Pair<Utterance, Long>>): Boolean {
        val times = said.filter { c.isIn(it.first) }
        if (times.size >= c.rule.mostADrive || times.isNotEmpty() && now - times.last().second < REPEAT_MS) return false
        return said.none { (u, at) -> u.ruleId in c.rule.notAfter && now - at < REPEAT_MS }
    }

    /** Any of the point's phrases but the one it was last said with. */
    private fun words(c: Choice, said: List<Pair<Utterance, Long>>): String {
        val all = (if (c.mended) c.rule.praise else c.rule.phrases).map { it.replace("{habit}", c.finding.habit.orEmpty()) }
        val last = said.lastOrNull { c.isIn(it.first) }?.first?.text
        return pick(all.filter { it != last }.ifEmpty { all })
    }

    private fun why(c: Choice) = when {
        c.good -> Why.PRAISE
        c.rule.kind == Kind.AFTER -> Why.AFTER
        else -> Why.HABIT
    }

    override fun spoken(u: Utterance, atMs: Long) {
        if (u.why == Why.PRAISE) cleanAt.remove(u.ruleId)
        if (u.why != Why.PRAISE || rules[u.ruleId]?.kind == Kind.PRAISE) waiting.remove(u.ruleId)
    }

    private companion object {
        const val RARE_GAP_MS = 10 * 60_000L
        const val OFTEN_GAP_MS = 60_000L
        const val REPEAT_MS = 5 * 60_000L
        const val PRAISE_LIFE_MS = 20_000L
        const val AFTER_LIFE_MS = 60_000L
        const val PRAISE_AFTER_CHANCES = 3
        /** What a rule is about when any fault at all would make its praise untrue. */
        const val EVERYTHING = "everything"
        /** A fault and something good about the same thing within this long are one event. */
        const val SAME_EVENT_MS = 10_000L
    }
}

/**
 * A lesson's way of speaking, about the rules in [ruleIds] only, whatever the coach's level: their findings all like
 * habits, a minute apart, and a clean chance earns praise, said when quiet or at a standstill. After three clean chances
 * in a row the lesson fades: no more praise, and a mistake is spoken only five minutes after the last thing said. The
 * fade lasts until such a mistake is spoken.
 */
internal class LessonPolicy(rules: List<Rule>, private val ruleIds: Set<String>, private val pick: (List<String>) -> String = { it.first() }) : SpeechPolicy {
    private val rules = rules.associateBy { it.id }
    private val habits = LinkedHashMap<String, Long>()
    private val praise = LinkedHashMap<String, Long>()
    private var run = 0
    private var faded = false

    override fun found(f: Finding) {
        if (f.ruleId !in ruleIds) return
        habits[f.ruleId] = f.tMs
        run = 0
        praise.clear()
    }

    override fun clean(ruleId: String, atMs: Long) {
        if (ruleId !in ruleIds) return
        run++
        if (run >= FADE_AFTER_CLEAN) {
            faded = true
            praise.clear()
        }
        if (!faded && rules.getValue(ruleId).praise.isNotEmpty()) praise[ruleId] = atMs
    }

    override fun age(nowMs: Long) {
        if (habits.isNotEmpty()) habits.values.removeAll { nowMs - it > HABIT_LIFE_MS }
        if (praise.isNotEmpty()) praise.values.removeAll { nowMs - it > HABIT_LIFE_MS }
    }

    override fun gapMs() = if (faded) FADED_GAP_MS else LESSON_GAP_MS

    override fun pick(m: Moment, recent: Recent, gate: SpeechGate): Utterance? =
        (if (habits.isNotEmpty() && gate.quiet(m)) habit() else null)
            ?: praise(m, recent, gate)

    override fun spoken(u: Utterance, atMs: Long) {
        when (u.why) {
            Why.HABIT -> {
                habits.remove(u.ruleId)
                faded = false
            }
            Why.AFTER -> Unit
            Why.PRAISE -> praise.remove(u.ruleId)
        }
    }

    private fun habit(): Utterance? {
        for ((id, at) in habits) {
            val rule = rules.getValue(id)
            if (rule.phrases.isNotEmpty()) return Utterance(id, pick(rule.phrases), Why.HABIT, at)
        }
        return null
    }

    private fun praise(m: Moment, recent: Recent, gate: SpeechGate): Utterance? {
        if (praise.isEmpty() || !(gate.quiet(m) || gate.standstill(m, recent))) return null
        val id = praise.keys.first()
        return Utterance(id, pick(rules.getValue(id).praise), Why.PRAISE, m.tMs)
    }

    private companion object {
        const val LESSON_GAP_MS = 60_000L
        const val FADED_GAP_MS = 5 * 60_000L
        const val FADE_AFTER_CLEAN = 3
    }
}
