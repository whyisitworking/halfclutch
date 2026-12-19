package dev.cardiag.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.R
import dev.cardiag.app.Recorder
import dev.cardiag.drive.DriveInfo
import dev.cardiag.ui.engine.EngineCanvas
import dev.cardiag.ui.engine.EngineState
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The same engine, at rest until the board wakes it; and what to do when something is wrong. */
@Composable
fun HomeScreen(recorder: Recorder, engine: EngineState, drives: List<DriveInfo>, onAction: (HomeAction) -> Unit, onDrives: () -> Unit) {
    val paper = LocalPaper.current
    val state by recorder.state.collectAsStateWithLifecycle()
    val text by produceState(homeText(state, recorder.snapshot(), recorder.profile.name, drives.size, drives.firstOrNull()?.startedAtMs, System.currentTimeMillis()), state, drives) {
        while (true) {
            value = homeText(state, recorder.snapshot(), recorder.profile.name, drives.size, drives.firstOrNull()?.startedAtMs, System.currentTimeMillis())
            delay(500)
        }
    }
    Column(Modifier.fillMaxSize().paperBackground().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Cardiag", Modifier.weight(1f).semantics { heading() }, color = paper.ink, style = Title)
            StatusMark(text.status, when { state.recording && !state.paused -> paper.red; text.connected -> paper.ink; else -> null })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            EngineCanvas(engine, recorder.history, recorder::flags, Modifier.fillMaxWidth().aspectRatio(390f / 342f).semantics { contentDescription = "The engine drawing" }, withLine = false)
            Column(Modifier.padding(horizontal = 22.dp)) {
                Text(text.heading, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, color = paper.ink, style = Headline)
                Text(text.sentence, Modifier.padding(top = 8.dp, bottom = 18.dp), color = paper.soft, style = Body)
                Rule(strong = true)
                HomeRow("Past drives", text.drives, enabled = drives.isNotEmpty(), onDrives)
                Rule()
                HomeRow("Scan for codes", text.scan, enabled = false) {}
                Rule()
                Spacer(Modifier.height(16.dp))
            }
        }
        InkButton(onClick = { onAction(text.action) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) { ButtonText(text.button) }
    }
}

@Composable
private fun HomeRow(title: String, detail: String, enabled: Boolean, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Row(Modifier.fillMaxWidth().clickable(enabled, onClick = onClick).heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) paper.ink else paper.soft, style = Strong)
            Text(detail, color = paper.soft, style = Small)
        }
        if (enabled) Icon(painterResource(R.drawable.ic_next), null, Modifier.size(24.dp), tint = paper.ink)
    }
}

/** A plain list until the drives themselves are designed in (plan 3). */
@Composable
fun DrivesScreen(drives: List<DriveInfo>, onBack: () -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.fillMaxSize().paperBackground().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 8.dp, end = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), "Back", tint = paper.ink) }
            Text("Past drives", Modifier.semantics { heading() }, color = paper.ink, style = Title)
        }
        Box(Modifier.padding(horizontal = 22.dp)) { Rule(strong = true) }
        LazyColumn(Modifier.weight(1f)) {
            items(drives, key = { it.id }) { drive ->
                Column(Modifier.padding(horizontal = 22.dp).semantics(mergeDescendants = true) {}) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(startText(drive.startedAtMs), color = paper.ink, style = Strong)
                            Text(notes(drive), color = paper.soft, style = Small)
                        }
                        Text(clock(drive.lengthMs), color = paper.ink, style = Strong)
                    }
                    Rule()
                }
            }
        }
    }
}

private fun startText(startedAtMs: Long): String {
    val at = Instant.ofEpochMilli(startedAtMs).atZone(ZoneId.systemDefault())
    val day = dayText(at.toLocalDate(), LocalDate.now()).replaceFirstChar { it.uppercase() }
    return "$day, ${at.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))}"
}

internal fun notes(drive: DriveInfo): String = buildList {
    if (drive.demo) add("Demo")
    if (drive.lengthMs < 30_000) add("Short")
    add(if (drive.gaps.isEmpty()) "No gaps" else if (drive.gaps.size == 1) "1 gap" else "${drive.gaps.size} gaps")
}.joinToString(", ").lowercase().replaceFirstChar { it.uppercase() }
