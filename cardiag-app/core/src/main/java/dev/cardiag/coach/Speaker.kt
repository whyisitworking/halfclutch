package dev.cardiag.coach

/** How much the coach may say aloud. */
enum class Level { SILENT, RARE, OFTEN }

enum class Why { HABIT, AFTER, PRAISE }

/** Something the coach may say now. [findingMs] is when its finding was made. */
data class Utterance(val ruleId: String, val text: String, val why: Why, val findingMs: Long)

/**
 * Decides when the coach may speak, through a [SpeechGate] and a policy: the coach's at [level], or a lesson's while
 * [lesson] returns a set of rule ids. It only decides: the caller plays the sound, then calls [spoken]. Call [found] and
 * [clean] as the detectors' chances close, and [next] on every moment, after the moment is in `recent`. One drive's
 * state lives here; [reset] starts a new drive. [level] only matters as `SILENT` in a lesson.
 */
class Speaker(
    private val rules: List<Rule>,
    private val level: () -> Level,
    private val pick: (List<String>) -> String = { it.first() },
    private val lesson: () -> Set<String>? = { null },
) {
    private val gate = SpeechGate()
    private var coach = CoachPolicy(rules, Level.RARE, pick)
    private var teaching: Set<String>? = null

    init { reset() }

    val said: List<Pair<Utterance, Long>> get() = gate.said

    fun found(f: Finding) = policy().found(f)

    fun clean(ruleId: String) = policy().clean(ruleId)

    fun next(m: Moment, recent: Recent, listening: Boolean): Utterance? {
        val level = level()
        policy().muted = level == Level.SILENT || listening
        if (level != Level.SILENT) coach.level = level
        return gate.next(m, recent)
    }

    /** The caller has said [u], at [atMs]. */
    fun spoken(u: Utterance, atMs: Long) = gate.spoken(u, atMs)

    /** The caller stopped [u] before it was said: it frees the voice, and counts as not said. */
    fun dropped(u: Utterance) = gate.dropped(u)

    /** The lesson was stopped mid-drive: what it queued is not said. */
    fun leaveLesson() {
        teaching = null
        gate.policy = coach
    }

    fun reset() {
        coach = CoachPolicy(rules, Level.RARE, pick)
        teaching = null
        gate.begin(rules, coach)
    }

    /** The gate, with the policy [lesson] calls for now. */
    private fun policy(): SpeechGate {
        val set = lesson()
        if (set != teaching) {
            teaching = set
            gate.policy = if (set == null) coach else LessonPolicy(rules, set, pick)
        }
        return gate
    }
}
