package dev.cardiag.ui

import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Practice
import dev.cardiag.recording.RecorderState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** A row of the lessons list: what the skill is, and [when] it was last practised or why it cannot be now. */
internal data class LessonRow(val id: String, val title: String, val line: String, val `when`: String, val dimmed: Boolean)

/** An engine this warm, in °C, has nothing left to warm up. */
private const val WARM_C = 70f

/**
 * Every lesson of the [book], in its order. [chosen] is the lesson chosen for the next drive, or being practised on
 * this one when [practising]; a cold-only lesson is
 * dimmed only when the coolant is known to be warm. [clock] says when a practice ended: "18 December at 6:40 pm".
 */
internal fun lessonRows(book: LessonBook, last: (String) -> Practice?, coolantC: Float?, chosen: String?, practising: Boolean, clock: (Long) -> String): List<LessonRow> =
    book.lessons.map { l ->
        val warm = l.coldOnly && coolantC != null && coolantC >= WARM_C
        val `when` = when {
            l.id == chosen -> if (practising) "Practising on this drive" else "Chosen for the next drive"
            warm -> "Your engine is warm now"
            else -> last(l.id)?.let { "Practised ${clock(it.endedAtWallMs)}" } ?: "Not practised yet"
        }
        LessonRow(l.id, l.title, l.line, `when`, warm && l.id != chosen)
    }

internal const val PRACTISE_LESSON = "Practise on the next drive"

/** The foot of lesson [id]'s page: Stop while it is the lesson [chosen] or being practised, else Practise. */
internal fun lessonFoot(id: String, chosen: String?) = if (id == chosen) STOP_LESSON else PRACTISE_LESSON

/** A lesson's example plays as the sample drive, which takes the adapter's place, so only while none is connected. */
internal fun examplePlays(car: RecorderState): Boolean = !car.connected

/** "today at 6:40 pm", "18 December at 6:40 pm" */
internal fun dayAndTime(wallMs: Long, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
    val at = Instant.ofEpochMilli(wallMs).atZone(zone)
    return "${dayText(at.toLocalDate(), today).replaceFirstChar { it.lowercase(locale) }} at ${timeText(at, locale)}"
}
