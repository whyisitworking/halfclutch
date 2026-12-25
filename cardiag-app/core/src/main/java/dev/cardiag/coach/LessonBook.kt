package dev.cardiag.coach

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A moment from a sample drive, played on the engine screen, with a line saying what it shows. */
@Serializable
data class Example(val asset: String, val line: String)

/** One skill: [learn] is read aloud while parked, and says at its end what the coach can and cannot judge. */
@Serializable
data class Lesson(val id: String, val title: String, val line: String, val learn: List<String>, val example: Example?) {
    /** What the coach speaks about when this is worked on: mistakes first. None for a lesson that is only to learn from. */
    val reasons: List<Reason> get() = Reason.entries.filter { it.lesson == id }
}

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
