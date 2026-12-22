package dev.cardiag.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Level

@Composable
internal fun CoachSheet(state: CoachState, habits: List<String>, actions: ScreenActions, close: () -> Unit) {
    val text = coachSheet(state, habits)
    PaperSheet(close) { c ->
        Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, bottom = 22.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("Coach", Type.title, Modifier.weight(1f)) { c.ink }
                if (text.settings) Switch(
                    state.on, { actions.coach(it, state.level) },
                    Modifier.semantics { contentDescription = "Coach on" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = c.paper, checkedTrackColor = c.ink, checkedBorderColor = c.ink,
                        uncheckedThumbColor = c.soft, uncheckedTrackColor = c.paper, uncheckedBorderColor = c.soft,
                    ),
                )
            }
            text.lesson?.let { Lesson(it, text.lessonNote, c, actions) }
            if (text.settings) Settings(state, text, c, actions) else Words(NEEDS_CAR, Type.body, Modifier.padding(top = 4.dp)) { c.soft }
            LessonsRow(c, actions::openLessons)
        }
    }
}

/** The way to the lessons, now that they have no icon of their own (D64). */
@Composable
private fun LessonsRow(c: PaperColors, open: () -> Unit) = Row(
    Modifier.padding(top = 18.dp).fillMaxWidth().heightIn(min = 56.dp).pressable(clickLabel = "open the lessons", onClick = open).drawBehind { drawRect(c.rule, size = size.copy(height = 1.dp.toPx())) },
    verticalAlignment = Alignment.CenterVertically,
) {
    Words("Lessons", Type.row, Modifier.weight(1f)) { c.ink }
    Image(painterResource(R.drawable.ic_chevron), null, colorFilter = ColorFilter.tint(c.ink))
}

/** The lesson chosen or being practised, and beside it the way to let go of it; under it, grey, the [note]. */
@Composable
private fun Lesson(line: String, note: String?, c: PaperColors, actions: ScreenActions) {
    Row(Modifier.padding(top = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Words(line, Type.strong, Modifier.weight(1f)) { c.ink }
        Box(Modifier.heightIn(min = 48.dp).pressable(onClick = actions::stopLesson).buttonFace(false) { c.ink }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Words(STOP_LESSON, Type.strong) { c.ink }
        }
    }
    note?.let { Words(it, Type.body, Modifier.padding(top = 4.dp)) { c.soft } }
}

/** What can be set, for a car Cardiag can read. It is laid out in the sheet's column. */
@Composable
private fun Settings(state: CoachState, text: CoachSheetText, c: PaperColors, actions: ScreenActions) {
    Words(COACH_LEAD, Type.body, Modifier.padding(top = 4.dp)) { c.soft }
    Words(VOICE_LABEL, Type.strong, Modifier.padding(top = 18.dp)) { c.ink }
    Levels(state, c, actions)
    Words(text.level, Type.body, Modifier.padding(top = 8.dp)) { c.soft }
    Words(SPEAKS_LABEL, Type.strong, Modifier.padding(top = 18.dp)) { c.ink }
    Bullets(text.names) { c.ink }
    // the drawing's sheet is taller than its words, so the foot stands well below the list
    Words(COACH_FOOT, Type.body, Modifier.padding(top = 56.dp)) { c.soft }
}

/** Silent, Rare and Often, side by side in one outlined row; the chosen one is filled. */
@Composable
private fun Levels(state: CoachState, c: PaperColors, actions: ScreenActions) {
    val shape = RoundedCornerShape(4.dp)
    Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(shape).border(1.dp, c.ink, shape).selectableGroup()) {
        Level.entries.forEachIndexed { i, level ->
            val chosen = level == state.level
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(chosen, interactionSource = null, indication = null, role = Role.RadioButton) { actions.coach(state.on, level) }
                    .drawBehind {
                        if (chosen) drawRect(c.ink)
                        if (i > 0) drawRect(c.ink, size = size.copy(width = 1.dp.toPx()))
                    },
                contentAlignment = Alignment.Center,
            ) {
                Words(level.name.lowercase().replaceFirstChar { it.uppercase() }, Type.strong.copy(textAlign = TextAlign.Center)) { if (chosen) c.paper else c.ink }
            }
        }
    }
}
