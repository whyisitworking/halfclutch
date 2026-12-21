package dev.cardiag.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachState
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.RecorderState
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.words.Hearing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The car as it is now: grey and still until the adapter is connected, then alive. Laid out as website/page.html. */
@Composable
internal fun LiveScreen(car: LiveSource, hearing: Hearing, engine: EngineState, nowMs: () -> Long, coach: StateFlow<CoachState>, habits: List<String>, actions: ScreenActions) {
    val state by car.state.collectAsStateWithLifecycle()
    val shown = savedBriefly(state)
    val text = ticking(200, shown) { liveText(shown, car.snapshot(), engine.hot, nowMs(), coach.value) }
    val readout = text.part { it.readout }
    var summaryOpen by rememberSaveable { mutableStateOf(false) }
    CarScreen(
        engine, readout,
        top = { inks -> TopBar(text, inks, actions) { awake -> CoachButton(coach, habits, awake, inks, actions) } },
        bottom = { inks -> Buttons(text, Kept(state.marks, state.words, state.wordsLost, hearing), inks, actions) },
        message = { inks -> DriveDoneOrMessage(text, readout, inks) { summaryOpen = true } },
    )
    // closed for good once the summary is gone, so it never opens by itself on a later drive
    val summary = coach.collectAsStateWithLifecycle().value.summary
    LaunchedEffect(summary) { if (summary == null) summaryOpen = false }
    if (summaryOpen) summary?.let { SummarySheet(it) { summaryOpen = false } }
}

/** After a drive the engine-off line stands in the sentence's place, and opens the summary. */
@Composable
private fun DriveDoneOrMessage(text: State<LiveText>, readout: State<Readout>, inks: Inks, open: () -> Unit) {
    val line by text.part { it.driveDone }
    val done = line
    if (done != null) DriveDoneLine(done, inks, open) else Message(readout, inks)
}

/** "Saved" shows for four seconds after a drive ends, and not again when the screen is reopened. */
@Composable
private fun savedBriefly(state: RecorderState): RecorderState {
    var recordedHere by remember { mutableStateOf(state.recording) }
    var showSaved by remember { mutableStateOf(false) }
    LaunchedEffect(state.recording) {
        if (state.recording) { recordedHere = true; showSaved = false }
        else if (recordedHere) { showSaved = true; delay(4_000); showSaved = false }
    }
    return if (showSaved || state.recording) state else state.copy(savedMs = null)
}

/**
 * Whether there is a car and whether it is being recorded; on the right the way to past drives.
 * The sample is one step deeper than the car, so it has a way back instead, which also ends it.
 */
@Composable
private fun TopBar(text: State<LiveText>, inks: Inks, actions: ScreenActions, coach: @Composable (awake: Boolean) -> Unit) {
    val status by text.part { it.status }
    val mark by text.part { it.mark }
    val awake by text.part { it.readout.awake }
    val sample by text.part { it.sample }
    if (sample) return BackBar("Sample drive", "End the sample", inks, actions::back) {
        Words(status, Type.medium) { if (mark == StatusMark.RED) inks.red else inks.ink }
    }
    Row(Modifier.fillMaxWidth().topBar(), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(10.dp).drawBehind {
            val color = if (mark == StatusMark.RED) inks.red else inks.ink
            val line = 1.5.dp.toPx()
            if (mark == StatusMark.EMPTY) drawRect(color, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), style = Stroke(line)) else drawRect(color)
        })
        Words(status, Type.medium, Modifier.weight(1f).padding(start = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            when { mark == StatusMark.RED -> inks.red; awake -> inks.ink; else -> inks.soft }
        }
        coach(awake)
        // as quiet as the status without an adapter, though the scan and past drives can be opened either way
        val tint = if (awake) inks.range.awake.ink else inks.range.asleep.soft
        BarIcon(R.drawable.ic_scan, "Scan the car", tint, atEnd = true, actions::openScan)
        // the page's 48 dp buttons 8 apart, with the clock's on the margin
        Spacer(Modifier.width(20.dp))
        BarIcon(R.drawable.ic_history, "Your drives", tint, atEnd = true, actions::openDrives)
    }
}

@Composable
private fun Buttons(text: State<LiveText>, kept: Kept, inks: Inks, actions: ScreenActions) {
    val action by text.part { it.action }
    val label by text.part { it.button }
    val awake by text.part { it.readout.awake }
    // said only once it is really on storage
    var seen by remember { mutableStateOf(kept) }
    var news by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(kept) { news = notice(seen, kept); seen = kept; if (news != null) { delay(1_800); news = null } }
    val marking = action == MainAction.MARK
    val told = news.takeIf { marking }
    val listening = marking && kept.hearing.listening
    val heldMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val hold = if (marking) ({ actions.markAndListen(heldMs) }) else null

    Row(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, bottom = 16.dp).height(IntrinsicSize.Min)) {
        Row(
            Modifier.weight(1f).fillMaxHeight().heightIn(min = 72.dp).pressable(
                enabled = action != MainAction.WAIT,
                holdLabel = if (listening) "finish speaking" else "mark it and say what happened",
                onHold = hold,
            ) { actions.press(action) }.drawBehind {
                val corner = CornerRadius(4.dp.toPx())
                val line = 2.dp.toPx()
                if (awake) drawRoundRect(inks.ink, cornerRadius = corner)
                else drawRoundRect(inks.soft, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, Stroke(line))
            },
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (action == MainAction.RECORD) Spacer(Modifier.size(18.dp).drawBehind { drawCircle(inks.red) })
            Words(if (listening) "Listening…" else told ?: label, Type.button.copy(textAlign = TextAlign.Center), Modifier.semantics { if (told != null) liveRegion = LiveRegionMode.Polite }) {
                if (awake) inks.paper else inks.soft
            }
        }
        AnimatedVisibility(marking, enter = expandHorizontally(settle()), exit = shrinkHorizontally(settle())) {
            Spacer(
                Modifier.padding(start = 12.dp).width(72.dp).fillMaxHeight().heightIn(min = 72.dp).pressable(onClick = actions::stopRecording).semantics { contentDescription = "Stop recording" }.drawBehind {
                    val line = 2.dp.toPx()
                    val square = 22.dp.toPx()
                    drawRoundRect(inks.ink, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(4.dp.toPx()), Stroke(line))
                    drawRect(inks.ink, Offset((size.width - square) / 2, (size.height - square) / 2), Size(square, square))
                },
            )
        }
    }
}
