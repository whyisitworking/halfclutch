package dev.cardiag.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Lesson
import dev.cardiag.coach.LessonBook
import dev.cardiag.drive.DriveInfo
import dev.cardiag.coach.spokenLength
import dev.cardiag.recording.PastDrive
import dev.cardiag.recording.RecorderState
import kotlinx.coroutines.flow.StateFlow

/** What to work on (D66): everything, or one skill, each of which opens its lesson. The coach's switch is on the main screen alone (D71). */
@Composable
internal fun PracticeScreen(lessons: LessonBook, coach: CoachState, actions: ScreenActions) =
    Page("Practice", Back(HOME), actions, if (coach.on) "${working(coach.focus, lessons)}." else "$COACH_OFF Turn it on from Home.") { sizes, colors ->
        item { Item("Everything", "A bit of each, as it comes up", sizes, colors, Modifier.pressable { actions.workOn(null) }, first = true, chosen = coach.focus == null) }
        items(lessons.lessons, key = { it.id }) {
            Item(it.title, it.line, sizes, colors, Modifier.pressable(clickLabel = "open the lesson") { actions.openLesson(it.id) }, chosen = coach.focus == it.id, key = skillKey(it))
        }
    }

/** By what the name of [lesson] is found in the list and on its page (Carried.kt). */
private fun skillKey(lesson: Lesson) = "skill ${lesson.id}"

/**
 * One skill (D48, D66): what to do in a sentence, the lesson to listen to or, folded away, to read, what the coach
 * listens for, and how it went on the last drive. The example plays only while no adapter is connected.
 */
@Composable
internal fun LessonScreen(lesson: Lesson, chosen: Boolean, from: DriveInfo?, drives: List<PastDrive>, car: RecorderState, reading: StateFlow<Boolean>, actions: ScreenActions) {
    val now by reading.collectAsStateWithLifecycle()
    val today = today()
    val text = remember(lesson) { lesson.learn.joinToString(" ") }
    val last = remember(lesson, drives, today) { lastTime(lesson, drives, today) }
    val hears = lesson.reasons
    val bar = when {
        hears.isEmpty() -> emptyList()
        chosen -> listOf(BarButton("Work on everything") { actions.workOn(null) })
        else -> listOf(BarButton("Work on ${lesson.title.lowercase()}") { actions.workOn(lesson.id) })
    }
    val back = remember(from, today) { if (from == null) Back("Practice") else Back(driveTitle(from, today), "Back to the drive", nameKey(from)) }
    Page(lesson.title, back, actions, lesson.line, bar = bar, key = skillKey(lesson)) { sizes, colors ->
        item {
            Item(
                if (now) "Stop" else "Listen", "Why it matters, and how to do it", sizes, colors,
                Modifier.pressable { if (now) actions.stopListening() else actions.listen(text) }, first = true, right = spokenLength(text).removePrefix("About "),
            )
        }
        lesson.example?.let { example ->
            item {
                val plays = examplePlays(car)
                Item("See an example", if (plays) example.line else "Unplug the adapter to see it.", sizes, colors, Modifier.pressable(plays) { actions.playExample(example.asset) }, dimmed = !plays)
            }
        }
        item {
            Column {
                Heading("I’ll listen for", sizes, colors)
                if (hears.isEmpty()) Plain("Nothing yet. I can’t judge this one, so it’s only to learn from.", sizes, colors.soft)
                for (r in hears) Plain(r.title, sizes, colors.ink, Modifier.padding(vertical = 3.dp))
                if (hears.isNotEmpty() && last != null) {
                    Heading("Last time", sizes, colors)
                    Plain(last, sizes, colors.ink)
                }
                Spacer(Modifier.height(14.dp))
            }
        }
        item {
            Unfolds("Read it instead", null, null, sizes, colors) {
                Column(Modifier.padding(bottom = 6.dp)) { for (p in lesson.learn) Plain(p, sizes, colors.soft, Modifier.padding(bottom = 10.dp)) }
            }
        }
    }
}

/** A lesson's example takes the adapter's place, so only while none is connected. */
internal fun examplePlays(car: RecorderState): Boolean = !car.connected
