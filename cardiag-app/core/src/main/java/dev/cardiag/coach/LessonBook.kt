package dev.cardiag.coach

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One figure a lesson's review compares with the last practice. With no [evidence] it is the rule's
 * "found of chances", e.g. "3 of 40"; with [evidence] it is that detector figure in [unit], e.g.
 * "1,900 rpm". [better] and [worse] are said when it moved; [next] is the advice when it is the worst.
 */
@Serializable
data class Measure(
    val ruleId: String,
    val label: String,
    val evidence: String? = null,
    val unit: String = "",
    val better: String,
    val worse: String,
    val next: String,
)

/** A moment from a sample drive, played on the engine screen, with a line saying what it shows. */
@Serializable
data class Example(val asset: String, val line: String)

/**
 * One skill: [learn] is read aloud while parked, [listensFor] lists what the coach listens for, and
 * [rules] are what the lesson speaks about on a practice drive. Its [measures] may also read a rule it
 * does not speak about. [coldOnly] lessons need a cold engine.
 */
@Serializable
data class Lesson(
    val id: String,
    val title: String,
    val line: String,
    val learn: List<String>,
    val listensFor: List<String>,
    val example: Example?,
    val rules: List<String>,
    val measures: List<Measure>,
    val minChances: Int,
    val nextWhenClean: String,
    val coldOnly: Boolean = false,
)

@Serializable
private data class LessonFile(val lessons: List<Lesson>)

/** The lessons, read from `lessons.json`. */
class LessonBook(val lessons: List<Lesson>) {
    fun lesson(id: String): Lesson? = lessons.firstOrNull { it.id == id }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun load(): LessonBook {
            val text = checkNotNull(LessonBook::class.java.getResource("/lessons.json")).readText()
            return LessonBook(json.decodeFromString<LessonFile>(text).lessons)
        }
    }
}
