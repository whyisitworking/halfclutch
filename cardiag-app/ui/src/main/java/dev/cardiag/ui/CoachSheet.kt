package dev.cardiag.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Level
import kotlinx.coroutines.flow.StateFlow

/**
 * The coach's speaker in the live screen's top bar, left of the clock, and the sheet it raises.
 * [habits] are the names of the habits it may speak about.
 */
@Composable
internal fun CoachButton(coach: StateFlow<CoachState>, habits: List<String>, connected: Boolean, inks: Inks, actions: ScreenActions) {
    val state by coach.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    // the box is placed so that its centre is 50 dp from the clock's, as on the drawing
    Box(Modifier.width(46.dp).height(38.dp).requiredSize(48.dp).pressable { open = true }.semantics { contentDescription = "Coach" }, contentAlignment = Alignment.Center) {
        Speaker(state, connected, inks)
    }
    if (open) CoachSheet(state, habits, actions) { open = false }
}

/** The coach's speaker as [speakerIcon] says, its waves red while it speaks. */
@Composable
internal fun Speaker(state: CoachState, connected: Boolean, inks: Inks, size: Dp = 24.dp) {
    val icon = speakerIcon(state, connected)
    val tint = when (icon) {
        SpeakerIcon.GREY -> inks.range.asleep.soft
        SpeakerIcon.OFF -> inks.range.awake.soft
        else -> inks.range.awake.ink
    }
    Box {
        Image(painterResource(R.drawable.ic_speaker), null, Modifier.size(size), colorFilter = ColorFilter.tint(tint))
        // grey keeps the setting's shape: crossed out when off, waves when it may speak
        val over = when {
            !state.on -> R.drawable.ic_speaker_off
            state.level == Level.SILENT -> null
            else -> R.drawable.ic_speaker_waves
        }
        if (over != null) Image(painterResource(over), null, Modifier.size(size), colorFilter = ColorFilter.tint(if (icon == SpeakerIcon.SPEAKING) inks.range.awake.red else tint))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CoachSheet(state: CoachState, habits: List<String>, actions: ScreenActions, close: () -> Unit) {
    val c = paperRange().awake
    val text = coachSheet(state, habits)
    ModalBottomSheet(
        onDismissRequest = close,
        // open all the way, so the foot line shows without dragging
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        containerColor = c.paper,
        contentColor = c.ink,
        tonalElevation = 0.dp,
        scrimColor = Color(0x52141819),
        // the words stand clear of the status and navigation bars
        contentWindowInsets = { BottomSheetDefaults.windowInsets },
        dragHandle = { Spacer(Modifier.padding(top = 10.dp, bottom = 14.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).drawBehind { drawRect(c.rule) }) },
    ) {
        Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, bottom = 22.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("Coach", Title, Modifier.weight(1f)) { c.ink }
                if (text.settings) Switch(
                    state.on, { actions.coach(it, state.level) },
                    Modifier.semantics { contentDescription = "Coach on" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = c.paper, checkedTrackColor = c.ink, checkedBorderColor = c.ink,
                        uncheckedThumbColor = c.soft, uncheckedTrackColor = c.paper, uncheckedBorderColor = c.soft,
                    ),
                )
            }
            if (text.settings) Settings(state, text, c, actions) else Words(NEEDS_CAR, Type.body, Modifier.padding(top = 4.dp)) { c.soft }
        }
    }
}

/** What can be set, for a car Cardiag can read. It is laid out in the sheet's column. */
@Composable
private fun Settings(state: CoachState, text: CoachSheetText, c: PaperColors, actions: ScreenActions) {
    Words(COACH_LEAD, Type.body, Modifier.padding(top = 4.dp)) { c.soft }
    Words(VOICE_LABEL, Type.strong, Modifier.padding(top = 18.dp)) { c.ink }
    Levels(state, c, actions)
    Words(text.level, Type.body, Modifier.padding(top = 8.dp)) { c.soft }
    Words(SPEAKS_LABEL, Type.strong, Modifier.padding(top = 18.dp)) { c.ink }
    Column(Modifier.padding(top = 6.dp)) {
        for (name in text.names) Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.padding(top = 8.dp).size(6.dp).drawBehind { drawCircle(c.ink) })
            Words(name, Type.body) { c.ink }
        }
    }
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

/** The sheet's title, as the drawing's: Barlow Condensed, 26. */
internal val Title = Type.number.copy(fontSize = 26.sp, lineHeight = 28.6.sp)
