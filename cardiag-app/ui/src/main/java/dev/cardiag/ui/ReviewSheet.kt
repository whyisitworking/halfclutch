package dev.cardiag.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.LessonReview
import kotlinx.coroutines.flow.StateFlow

/**
 * The last lesson's review, raised over the screen by its engine-off line (D48), laid out as the summary is: the
 * lesson, the drive's length and roads; Listen, which reads it aloud with its numbers, since the car is parked; this
 * drive beside the last practice; what changed; what to try next time; and below, when the coach's [summary] has
 * something in it, the rest of the drive as the summary shows it. No score. [reading] is true while it is read aloud;
 * it stops when the sheet goes away.
 */
@Composable
internal fun ReviewSheet(review: LessonReview, summary: CoachSummary?, reading: StateFlow<Boolean>, actions: ScreenActions, close: () -> Unit) {
    val range = paperRange()
    val inks = remember(range) { Inks.awake(range) }
    // however the sheet goes away, its reading stops with it
    DisposableEffect(Unit) { onDispose(actions::stopListening) }
    PaperSheet(close) { c ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, bottom = 22.dp)) {
            Words(review.title, Title) { c.ink }
            Words(review.description, Type.body, Modifier.padding(top = 4.dp)) { c.soft }
            Listen(review.spoken(), reading, inks, actions)
            Table(review.rows, c)
            Words(review.change, LESSON_BODY, Modifier.padding(top = 12.dp)) { c.ink }
            Ruled("Next time", c) { Words(review.next.replaceFirstChar { it.uppercase() }, LESSON_BODY, Modifier.padding(top = 2.dp)) { c.ink } }
            val rest = remember(summary) { summary?.let { summarySheet(it).sections }.orEmpty() }
            if (rest.isNotEmpty()) {
                Words("The rest of the drive", Type.strong, Modifier.padding(top = 28.dp)) { c.ink }
                for (section in rest) Section(section, c)
            }
        }
    }
}

/** Each measure on a line, this drive in bold beside last time, under the two headings and a rule in full ink; nothing without measures. */
@Composable
private fun Table(rows: List<LessonReview.Row>, c: PaperColors) {
    if (rows.isNotEmpty()) Column(Modifier.padding(top = 6.dp)) {
        Row(Modifier.fillMaxWidth().drawBehind { drawRect(c.ink, Offset(0f, size.height - 1.dp.toPx()), size.copy(height = 1.dp.toPx())) }.padding(top = 6.dp, bottom = 4.dp)) {
            Spacer(Modifier.weight(1f))
            Words("This drive", HEAD, Modifier.width(COLUMN)) { c.soft }
            Words("Last time", HEAD, Modifier.width(COLUMN)) { c.soft }
        }
        for (row in rows) Row(
            Modifier.fillMaxWidth().drawBehind { drawRect(c.rule, Offset(0f, size.height - 1.dp.toPx()), size.copy(height = 1.dp.toPx())) }.padding(vertical = 9.dp),
        ) {
            Words(row.label, Type.body.copy(lineHeight = Type.body.fontSize * 1.35f), Modifier.weight(1f).padding(end = 12.dp)) { c.ink }
            Words(row.thisDrive, Type.strong.copy(textAlign = TextAlign.End), Modifier.width(COLUMN)) { c.ink }
            Words(row.lastTime, Type.body.copy(textAlign = TextAlign.End), Modifier.width(COLUMN)) { c.soft }
        }
    }
}

private val HEAD = Type.strong.copy(fontSize = 13.5.sp, textAlign = TextAlign.End)
private val COLUMN = 72.dp
