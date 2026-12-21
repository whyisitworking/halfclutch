package dev.cardiag.coach

import dev.cardiag.car.CarProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** SPOKEN rules may be said while driving. AFTER rules go to the summary, and at a standstill in Often. */
enum class Kind { SPOKEN, AFTER }

/**
 * One habit the coach watches for. [improve] and [well] are on-screen texts with `{n}` (times it happened)
 * and `{chances}`. Phrases are said aloud, so they carry no numbers.
 */
@Serializable
data class Rule(
    val id: String,
    val name: String,
    val reason: String,
    val kind: Kind,
    val needs: List<String>,
    val limits: Map<String, Float>,
    val phrases: List<String> = emptyList(),
    val praise: List<String> = emptyList(),
    val title: String,
    /** The title under "Went well": positive, e.g. "Neutral at stops". */
    val wellTitle: String,
    val improve: String,
    val well: String,
    val minChances: Int,
    /** Only a lesson uses this rule: the coach leaves it out. */
    val lessonOnly: Boolean = false,
)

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
