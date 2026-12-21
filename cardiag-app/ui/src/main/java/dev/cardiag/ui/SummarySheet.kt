package dev.cardiag.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.cardiag.coach.CoachSummary

/**
 * The engine-off line, in the sentence's place: in full ink even while the screen sleeps, between
 * two rules, with a chevron. Pressing it opens the summary.
 */
@Composable
internal fun DriveDoneLine(line: String, inks: Inks, open: () -> Unit) {
    val ink = inks.range.awake.ink
    Row(
        Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 10.dp, bottom = 12.dp).heightIn(min = 58.dp)
            .pressable(clickLabel = "open the summary", onClick = open)
            .drawBehind {
                val line = 1.dp.toPx()
                drawRect(inks.rule, size = size.copy(height = line))
                drawRect(inks.rule, Offset(0f, size.height - line), size.copy(height = line))
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(line, Type.strong, Modifier.weight(1f)) { ink }
        Image(painterResource(R.drawable.ic_chevron), null, colorFilter = ColorFilter.tint(ink))
    }
}

/** The last drive's summary, raised over the screen by its engine-off line. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SummarySheet(summary: CoachSummary, close: () -> Unit) {
    val c = paperRange().awake
    val text = summarySheet(summary)
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        containerColor = c.paper,
        contentColor = c.ink,
        tonalElevation = 0.dp,
        scrimColor = Color(0x52141819),
        contentWindowInsets = { BottomSheetDefaults.windowInsets },
        dragHandle = { Spacer(Modifier.padding(top = 10.dp, bottom = 14.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).drawBehind { drawRect(c.rule) }) },
    ) {
        // four long items may not fit a small phone
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = MARGIN, end = MARGIN, bottom = 22.dp)) {
            Words(SUMMARY_TITLE, Title) { c.ink }
            Words(text.description, Type.body, Modifier.padding(top = 4.dp)) { c.soft }
            for (section in text.sections) Section(section, c)
            Words(SUMMARY_FOOT, Type.body, Modifier.padding(top = 14.dp)) { c.soft }
        }
    }
}

/** A heading under a rule in full ink, then its items, each with a rule below. */
@Composable
private fun Section(section: SummarySection, c: PaperColors) {
    Column(Modifier.padding(top = 16.dp).fillMaxWidth().drawBehind { drawRect(c.ink, size = size.copy(height = 1.dp.toPx())) }) {
        Words(section.name, Type.strong, Modifier.padding(top = 10.dp, bottom = 2.dp)) { c.ink }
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
                Words(row.title, Type.strong.copy(lineHeight = Type.strong.fontSize * 1.35f)) { c.ink }
                Words(row.line, Type.body.copy(lineHeight = Type.body.fontSize * 1.42f), Modifier.padding(top = 2.dp)) { c.soft }
            }
        }
    }
}
