package dev.cardiag.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachState
import kotlinx.coroutines.flow.StateFlow

// Every action of the live screen but the big button, in one row just above it (D53).

/** Where an action stands in the row: the first on the left margin, the last on the right, the rest centred between. */
private enum class Spot { FIRST, MIDDLE, LAST }

/**
 * Scan, History, Lessons (when [lessons] is given) and Coach, each an icon with its name under it (the user's order).
 * History is the list of past drives.
 * The first and last stand on the margins, so the row's edges line up with the numbers above it.
 * Grey without an adapter, as the status is, though each can be opened either way.
 */
@Composable
internal fun ActionRow(awake: Boolean, inks: Inks, coach: StateFlow<CoachState>, habits: List<String>, actions: ScreenActions, lessons: (() -> Unit)? = null) {
    val tint = if (awake) inks.range.awake.ink else inks.range.asleep.soft
    Row(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        IconAction(R.drawable.ic_scan, "Scan", tint, Spot.FIRST, actions::openScan)
        IconAction(R.drawable.ic_history, "History", tint, Spot.MIDDLE, actions::openDrives)
        if (lessons != null) IconAction(R.drawable.ic_book, "Lessons", tint, Spot.MIDDLE, lessons)
        CoachAction(coach, habits, awake, inks, actions, Spot.LAST)
    }
}

@Composable
private fun IconAction(@DrawableRes icon: Int, name: String, tint: Color, place: Spot, onClick: () -> Unit) =
    Action(name, tint, place, onClick) { Image(painterResource(icon), null, colorFilter = ColorFilter.tint(tint)) }

/** The coach's speaker, showing its setting as before (D47); pressed, it opens the coach's sheet. */
@Composable
private fun CoachAction(coach: StateFlow<CoachState>, habits: List<String>, connected: Boolean, inks: Inks, actions: ScreenActions, place: Spot) {
    val state by coach.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    // the name greys with the speaker when the coach is off
    val tint = when {
        !connected -> inks.range.asleep.soft
        state.on -> inks.range.awake.ink
        else -> inks.range.awake.soft
    }
    Action("Coach", tint, place, onClick = { open = true }) { Speaker(state, connected, inks) }
    if (open) CoachSheet(state, habits, actions) { open = false }
}

/** An icon with its name under it, at least 64 × 56 dp to press, read out by its name. */
@Composable
private fun Action(name: String, tint: Color, place: Spot, onClick: () -> Unit, icon: @Composable () -> Unit) = Column(
    Modifier.widthIn(min = 64.dp).heightIn(min = 56.dp).pressable(onClick = onClick).semantics(mergeDescendants = true) {}.padding(vertical = 4.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    horizontalAlignment = when (place) { Spot.FIRST -> Alignment.Start; Spot.MIDDLE -> Alignment.CenterHorizontally; Spot.LAST -> Alignment.End },
) {
    icon()
    Words(name, Type.unit.copy(fontWeight = Type.medium.fontWeight, lineHeight = Type.unit.fontSize * 1.2f), maxLines = 1) { tint }
}
