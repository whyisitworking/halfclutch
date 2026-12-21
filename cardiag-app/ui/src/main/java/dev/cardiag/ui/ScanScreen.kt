package dev.cardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.recording.PastScan
import dev.cardiag.recording.RecorderState
import dev.cardiag.recording.ScanSource
import dev.cardiag.scan.ScanInfo

/**
 * The scan of the car, one step deeper than the live car (D46, D49): a status line and its hint; the recorder paper,
 * or for a car the app does not know its two questions first; and the earlier scans of this car, each with Share.
 * Opening it asks for a scan only when this run of the app has none to show ([ScanWish]); a paused or finished scan
 * waits for Continue or Scan again. Laid out as website/page.html.
 */
@Composable
internal fun ScanScreen(source: ScanSource, car: RecorderState, scans: List<PastScan>, sharing: Sharing, actions: ScreenActions) {
    val range = paperRange()
    val inks = remember(range) { Inks.awake(range) }
    val scan by source.scan.collectAsStateWithLifecycle()
    // a press of Scan, Continue or Scan again that has not started a scan yet
    var wanted by rememberSaveable { mutableStateOf(ScanWish.onOpen(source.scan.value)) }
    var parked by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var engine by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(wanted, scan) {
        val step = ScanWish.step(scan, wanted)
        wanted = step.wanted
        if (step.start) actions.startScan(null, null)
    }
    // a scan being packed for sharing cannot be written to meanwhile
    val packingScan = sharing.packing != null && scans.any { it.info.id == sharing.packing }
    val text = scanText(scan, wanted, parked, engine)
    val connected by rememberUpdatedState(car.connected)
    val reason by rememberUpdatedState(text.reason)
    Screen(inks) {
        BackBar("Scan", "Back to the car", inks, actions::back) {
            text.action?.let { action ->
                val free = action == ScanAction.PAUSE || !packingScan
                Box(Modifier.heightIn(min = 48.dp).offset(x = 8.dp).pressable(free) {
                    when (action) {
                        ScanAction.PAUSE -> actions.pauseScan()
                        ScanAction.CONTINUE, ScanAction.AGAIN -> { parked = null; engine = null; wanted = true }
                    }
                }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Words(action.word, Type.strong.copy(fontSize = 16.sp)) { if (free) inks.ink else inks.soft }
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = MARGIN)) {
            Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, bottom = 8.dp).heightIn(min = 50.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Words(text.status, Type.row.copy(lineHeight = 24.6.sp)) { inks.ink }
                if (text.hint.isNotEmpty()) Words(text.hint, Type.body.copy(lineHeight = 21.75.sp)) { inks.soft }
            }
            if (text.questions) {
                Questions(parked, engine, text.startable, inks, { parked = it }, { engine = it }) {
                    wanted = false
                    actions.startScan(parked, engine)
                }
            } else {
                ScanPaper(source.broadcast, source.asked, { connected }, { reason }, range)
            }
            val earlier = scans.filter { it.info.id != scan.open }
            if (earlier.isNotEmpty() && !text.questions) Earlier(earlier, sharing, inks, actions::shareScan)
        }
    }
}

/** A car the app does not know: nothing is sent until the user says it is parked and whether its engine runs. */
@Composable
private fun Questions(parked: Boolean?, engine: Boolean?, startable: Boolean, inks: Inks, onParked: (Boolean) -> Unit, onEngine: (Boolean) -> Unit, onStart: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 6.dp)) {
        Line(inks.range.awake.ink)
        Question("Is the car parked?", parked, inks, onParked)
        Question("Is the engine running?", engine, inks, onEngine)
        Words("Nothing is sent to the car until you start.", Type.body, Modifier.padding(top = 12.dp)) { inks.soft }
        Box(
            Modifier.padding(top = 22.dp).fillMaxWidth().height(72.dp).pressable(enabled = startable, onClick = onStart).drawBehind {
                val corner = CornerRadius(4.dp.toPx())
                val line = 2.dp.toPx()
                if (startable) drawRoundRect(inks.ink, cornerRadius = corner)
                else drawRoundRect(inks.soft, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, Stroke(line))
            },
            contentAlignment = Alignment.Center,
        ) {
            Words("Start scan", Type.button.copy(textAlign = TextAlign.Center)) { if (startable) inks.paper else inks.soft }
        }
    }
}

@Composable
private fun Question(words: String, answer: Boolean?, inks: Inks, onAnswer: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Words(words, Type.row.copy(fontWeight = Type.medium.fontWeight), Modifier.weight(1f)) { inks.ink }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (yes in listOf(true, false)) {
            val chosen = answer == yes
            Box(
                Modifier.size(64.dp, 48.dp).semantics { selected = chosen }.pressable { onAnswer(yes) }.drawBehind {
                    val corner = CornerRadius(4.dp.toPx())
                    val line = 2.dp.toPx()
                    if (chosen) drawRoundRect(inks.ink, cornerRadius = corner)
                    else drawRoundRect(inks.ink, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, Stroke(line))
                },
                contentAlignment = Alignment.Center,
            ) {
                Words(if (yes) "Yes" else "No", Type.strong.copy(fontSize = 16.sp)) { if (chosen) inks.paper else inks.ink }
            }
        } }
    }
    Line(inks.range.awake.rule)
}

/** The scans of this car, newest first: a bold date, the rest grey under it, and Share, never for the scan being written. */
@Composable
private fun Earlier(scans: List<PastScan>, sharing: Sharing, inks: Inks, onShare: (ScanInfo) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 14.dp)) {
        Words("Earlier scans", Type.row, Modifier.padding(bottom = 8.dp)) { inks.ink }
        Line(inks.range.awake.ink)
        for (past in scans) {
            val info = past.info
            val title = remember(info) { scanTitle(info) }
            val free = sharing.packing == null
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Words(title, Type.row) { inks.ink }
                    Words(scanLine(info, past.answers), Type.body) { inks.soft }
                }
                val word = shareWord(info.id, sharing)
                Box(Modifier.heightIn(min = 48.dp).pressable(free, clickLabel = "share the scan of $title") { onShare(info) }.padding(start = 12.dp), contentAlignment = Alignment.Center) {
                    Words(word, Type.strong.copy(fontSize = 16.sp, textDecoration = TextDecoration.Underline)) { if (free) inks.ink else inks.soft }
                }
            }
            Line(inks.range.awake.rule)
        }
    }
}

@Composable
private fun Line(color: Color) = Spacer(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(color) })
