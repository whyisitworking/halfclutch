package dev.cardiag.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cardiag.coach.LessonReview
import kotlinx.coroutines.flow.StateFlow

/**
 * The last lesson's review, raised over the screen by its engine-off line (D48), laid out as the summary is: the
 * lesson, the drive's length and roads; Listen, which reads it aloud with its numbers, since the car is parked; this
 * drive beside the last practice; what changed; what to try next time; and at the foot, when there is a [rest], the
 * row that opens the coach's usual summary. No score. [reading] is true while it is read aloud; it stops when the
 * sheet goes away.
 */
@Composable
internal fun ReviewSheet(review: LessonReview, reading: StateFlow<Boolean>, actions: ScreenActions, rest: (() -> Unit)?, close: () -> Unit) {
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
            rest?.let { RestOfTheDrive(c, it) }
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

/** The row that opens the coach's usual summary, under a rule in full ink. */
@Composable
private fun RestOfTheDrive(c: PaperColors, open: () -> Unit) {
    Row(
        Modifier.padding(top = 28.dp).fillMaxWidth().drawBehind {
            val rule = 1.dp.toPx()
            drawRect(c.ink, size = size.copy(height = rule))
            drawRect(c.rule, Offset(0f, size.height - rule), size.copy(height = rule))
        }.pressable(clickLabel = "open the summary", onClick = open).padding(top = 12.dp, bottom = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Words("The rest of the drive", Type.row.copy(lineHeight = 22.1.sp)) { c.ink }
            Words("The coach’s usual summary", ROW_LINE, Modifier.padding(top = 2.dp)) { c.soft }
        }
        Image(painterResource(R.drawable.ic_chevron), null, colorFilter = ColorFilter.tint(c.ink))
    }
}

private val HEAD = Type.strong.copy(fontSize = 13.5.sp, textAlign = TextAlign.End)
private val COLUMN = 72.dp
