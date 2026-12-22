package dev.cardiag.coach

import dev.cardiag.car.CarProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What a finding of a rule means. SPOKEN is advice about something just happening. AFTER is advice about something a
 * little while back. PRAISE finds something good. REMINDER is advice when nothing was done wrong. REPORT is never said,
 * only summed up after the drive. Only a [fault] is ever "to improve".
 */
enum class Kind(val fault: Boolean) { SPOKEN(true), AFTER(true), PRAISE(false), REMINDER(false), REPORT(true) }

/**
 * One point the coach watches for, a habit or something good. [improve] and [well] are on-screen texts with `{n}`
 * (times it happened) and `{chances}`; a rule with no [well] never goes under "Went well". Phrases are said aloud on a
 * finding, so they carry no numbers, and [praise] once a habit is mended. A PRAISE rule's words are its phrases.
 */
@Serializable
data class Rule(
    val id: String,
    val name: String,
    val reason: String,
    val kind: Kind,
    val needs: List<String>,
    val limits: Map<String, Float>,
    /** The [limits] a lesson that speaks about this rule sets otherwise. */
    val inLesson: Map<String, Float> = emptyMap(),
    val phrases: List<String> = emptyList(),
    val praise: List<String> = emptyList(),
    val title: String = "",
    /** The title under "Went well": positive, e.g. "Neutral at stops". */
    val wellTitle: String = "",
    val improve: String = "",
    val well: String = "",
    /** Chances it takes to go under "Went well"; for a PRAISE rule, findings. */
    val minChances: Int,
    /** Findings it takes to be "to improve". */
    val minFound: Int = 1,
    /** Only a lesson uses this rule: the coach leaves it out. */
    val lessonOnly: Boolean = false,
    /**
     * What it judges, by the events of [Marks]. One event is never both praised and advised on: a fault takes back the
     * praise for every event they share. Praise about [EVERYTHING] is taken back by any fault.
     */
    val about: List<String> = emptyList(),
    /** Its clean chances can show the habit mended, so once said it earns its [praise]; without this the praise is for lessons alone. */
    val mends: Boolean = false,
    /** It may also be said at a standstill. */
    val atStop: Boolean = false,
    /** It makes sense only while the engine runs. */
    val engineOn: Boolean = false,
    /** The most times it is said in one drive. */
    val mostADrive: Int = 3,
    /** Rules whose advice this one would contradict: it is not said soon after them. */
    val notAfter: List<String> = emptyList(),
    /** The habit in words that fit "Your … is better than last drive"; none, and it is not compared. */
    val habit: String? = null,
)

/** What a rule is about when any fault at all would make its praise untrue. */
internal const val EVERYTHING = "everything"

/** The rule as a lesson that speaks about it has it. */
internal fun Rule.forLesson() = if (inLesson.isEmpty()) this else copy(limits = limits + inLesson)

@Serializable
private data class RuleFile(val voice: String, val voiceFile: String, val rules: List<Rule>)

/** The rules and the voice, read from `coach-rules.json`, and which of the rules a car can run. */
class RuleBook(val voice: String, val voiceFile: String, val rules: List<Rule>) {
    /** A rule is on when every signal it needs is trusted (likely or better). Lesson-only rules are left out. */
    fun active(profile: CarProfile): List<Rule> =
        rules.filter { !it.lessonOnly && it.needs.all(profile::trusted) }

    /** The rules with these [ids] whose signals are trusted, lesson-only or not. */
    fun forLesson(profile: CarProfile, ids: List<String>): List<Rule> =
        rules.filter { it.id in ids && it.needs.all(profile::trusted) }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun load(): RuleBook {
            val text = checkNotNull(RuleBook::class.java.getResource("/coach-rules.json")).readText()
            val file = json.decodeFromString<RuleFile>(text)
            return RuleBook(file.voice, file.voiceFile, file.rules)
        }
    }
}
