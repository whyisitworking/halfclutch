package dev.cardiag.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Practice
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

private const val LEAD = "Each lesson explains one skill while you’re parked, listens for it on your next drive, then compares that drive with your last practice."

/**
 * The lessons, one step deeper than the car (D48, D53): the lead line, then a row for each, saying what the skill is
 * and when it was [last] practised, or why it cannot be now. A press opens the lesson. No score, no progress.
 * [chosen] is the lesson chosen for the next drive, or being practised on this one when [practising]; [coolantC] is read again every second. Laid out as website/page.html.
 */
@Composable
internal fun LessonsScreen(book: LessonBook, last: StateFlow<Map<String, Practice?>>, coolantC: () -> Float?, chosen: String?, practising: Boolean, actions: ScreenActions) {
    val range = paperRange()
    val inks = remember(range) { Inks.awake(range) }
    val coolant by ticking(1_000, book, coolantC)
    // read off the main thread (LessonsModel)
    val practices by last.collectAsStateWithLifecycle()
    val today = remember(practices) { LocalDate.now() }
    val rows = remember(practices, coolant, chosen, practising) { lessonRows(book, practices::get, coolant, chosen, practising) { Formats.lessonDayAndTime(it, today) } }
    Screen(inks) {
        BackBar("Lessons", "Back to the car", inks, actions::back)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, bottom = MARGIN)) {
            Words(LEAD, Type.body.copy(lineHeight = 21.75.sp)) { inks.soft }
            Column(Modifier.padding(top = 14.dp)) {
                Line(inks.range.awake.ink)
                for (row in rows) {
                    Column(Modifier.fillMaxWidth().pressable(clickLabel = "open the lesson") { actions.openLesson(row.id) }.padding(top = 12.dp, bottom = 13.dp).alpha(if (row.dimmed) .7f else 1f)) {
                        Words(row.title, Type.row.copy(lineHeight = 22.1.sp)) { if (row.dimmed) inks.soft else inks.ink }
                        Words("${row.line} ${row.`when`}", ROW_LINE, Modifier.padding(top = 2.dp)) { inks.soft }
                    }
                    Line(inks.range.awake.rule)
                }
            }
        }
    }
}

/** The grey line under a row's title, as on the reference page. */
internal val ROW_LINE = Type.body.copy(fontSize = 14.5.sp, lineHeight = 20.3.sp)
