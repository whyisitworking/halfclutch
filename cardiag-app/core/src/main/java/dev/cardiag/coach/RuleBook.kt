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
    val improve: String,
    val well: String,
    val minChances: Int,
)

@Serializable
private data class RuleFile(val voice: String, val voiceFile: String, val rules: List<Rule>)

/** The rules and the voice, read from `coach-rules.json`, and which of the rules a car can run. */
class RuleBook(val voice: String, val voiceFile: String, val rules: List<Rule>) {
    /** A rule is on when every signal it needs is trusted. One that needs a pedal bit also needs both confirmed. */
    fun active(profile: CarProfile): List<Rule> = rules.filter { rule ->
        rule.needs.all(profile::trusted) && (rule.needs.none { it in PEDAL_BITS } || canSpeak(profile))
    }

    /** True when both pedal bits are confirmed against the car. */
    fun canSpeak(profile: CarProfile): Boolean = PEDAL_BITS.all(profile::confirmed)

    companion object {
        private val PEDAL_BITS = listOf("clutch_down", "brake_on")
        private val json = Json { ignoreUnknownKeys = true }

        fun load(): RuleBook {
            val text = checkNotNull(RuleBook::class.java.getResource("/coach-rules.json")).readText()
            val file = json.decodeFromString<RuleFile>(text)
            return RuleBook(file.voice, file.voiceFile, file.rules)
        }
    }
}
