package dev.cardiag.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.LessonReview
import kotlinx.coroutines.flow.StateFlow

/** The engine-off [line] of a past drive in the sentence's place, or [otherwise] without one; and the sheet it opens, shown while [open]. */
@Composable
internal fun DriveDoneOr(line: String?, open: Boolean, review: LessonReview?, summary: CoachSummary?, reading: StateFlow<Boolean>, actions: ScreenActions, inks: Inks, otherwise: @Composable () -> Unit) {
    if (line == null) otherwise() else DriveDoneLine(line, inks, if (review != null) "review" else "summary") { actions.openSheet(Sheet.DriveDone) }
    DriveDoneSheet(open, line != null, review, summary, null, reading, actions)
}

/**
 * The sheet that the words about a finished drive open, shown while [open]: the lesson's [review] with the rest of the
 * drive under it, or else the [summary], which ends in the [foot] when there is one. Nothing opens by itself, and the
 * sheet is closed for good once those words are no longer [told].
 */
@Composable
internal fun DriveDoneSheet(open: Boolean, told: Boolean, review: LessonReview?, summary: CoachSummary?, foot: String?, reading: StateFlow<Boolean>, actions: ScreenActions) {
    if (!told) LaunchedEffect(Unit) { actions.closeSheet(Sheet.DriveDone) }
    else if (open) {
        val close = { actions.closeSheet(Sheet.DriveDone) }
        if (review != null) ReviewSheet(review, summary, reading, actions, close) else summary?.let { SummarySheet(it, foot, close) }
    }
}

/** The engine-off line: in full ink, between two rules, with a chevron. Pressing it opens what it [opens]. */
@Composable
private fun DriveDoneLine(line: String, inks: Inks, opens: String, open: () -> Unit) {
    val ink = inks.colors.ink
    Row(
        Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 10.dp, bottom = 12.dp).heightIn(min = 58.dp)
            .pressable(clickLabel = "open the $opens", onClick = open)
            .drawBehind {
                val rule = 1.dp.toPx()
                drawRect(inks.rule, size = size.copy(height = rule))
                drawRect(inks.rule, Offset(0f, size.height - rule), size.copy(height = rule))
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(line, Type.strong, Modifier.weight(1f)) { ink }
        Image(painterResource(R.drawable.ic_chevron), null, colorFilter = ColorFilter.tint(ink))
    }
}

/** A drive's summary, raised over the screen by its engine-off line, with the [foot] under it if any. */
@Composable
private fun SummarySheet(summary: CoachSummary, foot: String?, close: () -> Unit) {
    val text = summarySheet(summary)
    PaperSheet(close) { c ->
        // four long items may not fit a small phone
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, bottom = 22.dp)) {
            Words(SUMMARY_TITLE, Type.title) { c.ink }
            Words(text.description, Type.body, Modifier.padding(top = 4.dp)) { c.soft }
            for (section in text.sections) Section(section, c)
            foot?.let { Words(it, Type.body, Modifier.padding(top = 14.dp)) { c.soft } }
        }
    }
}

/** A heading under a rule in full ink, then what is under it. */
@Composable
internal fun Ruled(heading: String, c: PaperColors, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = 16.dp).fillMaxWidth().drawBehind { drawRect(c.ink, size = size.copy(height = 1.dp.toPx())) }) {
        Words(heading, Type.strong, Modifier.padding(top = 10.dp, bottom = 2.dp)) { c.ink }
        content()
    }
}

/** A [Ruled] heading, then its items, each with a rule below. */
@Composable
internal fun Section(section: SummarySection, c: PaperColors) {
    Ruled(section.name, c) {
        for (row in section.rows) Row(
            Modifier.fillMaxWidth().drawBehind { drawRect(c.rule, Offset(0f, size.height - 1.dp.toPx()), size.copy(height = 1.dp.toPx())) }
                .padding(top = 9.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.padding(top = 6.dp).size(10.dp).drawBehind {
                if (section.good) drawCircle(c.ink)
                else drawCircle(c.red, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            })
            Column(Modifier.weight(1f)) {
                Words(row.title, Type.itemTitle) { c.ink }
                Words(row.line, Type.itemLine, Modifier.padding(top = 2.dp)) { c.soft }
            }
        }
    }
}
