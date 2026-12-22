package dev.cardiag.ui

import dev.cardiag.coach.CoachState
import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.LessonReview
import dev.cardiag.coach.Level

/** How the coach's speaker is drawn in the top bar. */
enum class SpeakerIcon { OFF, SILENT, MAY_SPEAK, SPEAKING, GREY }

/** [CoachState.known] is null until the car is known; only a car Cardiag can't read has no coach. */
private fun canCoach(s: CoachState) = s.known != false

fun speakerIcon(s: CoachState, connected: Boolean): SpeakerIcon = when {
    !connected || !canCoach(s) -> SpeakerIcon.GREY
    !s.on -> SpeakerIcon.OFF
    s.level == Level.SILENT -> SpeakerIcon.SILENT
    s.speaking != null -> SpeakerIcon.SPEAKING
    else -> SpeakerIcon.MAY_SPEAK
}

/** The one line under the three levels. */
fun levelLine(l: Level): String = when (l) {
    Level.SILENT -> "Silent: says nothing. Watches, and sums up after the drive."
    Level.RARE -> "Rare: at most one remark in ten minutes, praise or advice, and never while braking, turning or changing gear."
    Level.OFTEN -> "Often: at most one remark a minute, praise or advice, and never while braking, turning or changing gear."
}

internal const val COACH_LEAD = "Watches how you use the clutch, brake, accelerator and gears, and tells you about it. It can’t see the road."
internal const val VOICE_LABEL = "Voice while driving"
internal const val SPEAKS_LABEL = "It may speak about"
internal const val COACH_FOOT = "It speaks about more than these. Quick pull-aways and fast bends wait for the summary."
internal const val NEEDS_CAR = "The coach needs a car Cardiag can read."

internal const val STOP_LESSON = "Stop the lesson"
internal const val LESSON_SPEAKS = "The lesson speaks on this drive even with the coach off, but not on Silent."

/**
 * The words of the coach's sheet. Without a car Cardiag can read, it has no [settings], only one line.
 * [lesson] names the lesson chosen or being practised, which can be stopped, and [lessonNote] says the lesson
 * speaks even with the coach off, but not on Silent; both null without one.
 */
internal data class CoachSheetText(val settings: Boolean, val level: String, val names: List<String>, val lesson: String?, val lessonNote: String?)

/** [names] are the habits the coach may speak about. */
internal fun coachSheet(s: CoachState, names: List<String>) =
    CoachSheetText(canCoach(s), levelLine(s.level), names, s.lesson?.let { "Lesson: $it" }, s.lesson?.let { LESSON_SPEAKS })

/** The engine-off line: the lesson's headline, or else the summary's; none when the coach said nothing about the drive. */
internal fun doneLine(review: LessonReview?, summary: CoachSummary?) = review?.headline() ?: summary?.headline()

internal const val SUMMARY_TITLE = "How the drive went"
internal const val SUMMARY_FOOT = "Here until your next drive."

/** One habit in the summary: its title, and below it what happened. */
internal data class SummaryRow(val title: String, val line: String)

/** "Went well" or "To improve". [good] rows are marked with a full dot, the others with a red ring. */
internal data class SummarySection(val name: String, val good: Boolean, val rows: List<SummaryRow>)

/** The words of the summary's sheet. An empty section is left out. */
internal data class SummarySheetText(val description: String, val sections: List<SummarySection>)

internal fun summarySheet(s: CoachSummary) = SummarySheetText(
    s.description,
    listOfNotNull(
        SummarySection("Went well", true, s.well.map { SummaryRow(it.title, it.line) }).takeIf { it.rows.isNotEmpty() },
        SummarySection("To improve", false, s.improve.map { SummaryRow(it.title, improveLine(it)) }).takeIf { it.rows.isNotEmpty() },
    ),
)

/** What happened, why it matters, and whether it was said aloud and when, as sentences. */
private fun improveLine(i: CoachSummary.Item): String {
    val said = i.saidAt?.let { if (it == NOT_SAID) it else "Said aloud at $it" }
    return listOfNotNull(i.line, i.reason, said).joinToString(" ") { sentence(it) }
}

private const val NOT_SAID = "Not said aloud"

private fun sentence(s: String) = s.replaceFirstChar { it.uppercase() }.let { if (it.endsWith('.')) it else "$it." }
