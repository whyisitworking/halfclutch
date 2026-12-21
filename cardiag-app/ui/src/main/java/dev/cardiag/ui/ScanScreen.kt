package dev.cardiag.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.recording.PastScan
import dev.cardiag.recording.RecorderState
import dev.cardiag.recording.ScanSource
import dev.cardiag.recording.ScanWish
import java.time.LocalDate

/** A disabled button: a flat grey slab with faint words, never mistaken for an outlined one (D54). */
private fun Modifier.slab(inks: Inks) = drawBehind { drawRoundRect(inks.rule.copy(alpha = .45f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())) }

/** The faint words on a [slab]. */
private fun faint(inks: Inks) = inks.soft.copy(alpha = .55f)

/** The big button of the reference page, 72 dp: filled ink when it may be pressed, a grey slab when not. */
@Composable
private fun BigButton(words: String, enabled: Boolean, inks: Inks, modifier: Modifier = Modifier, icon: Int? = null, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().height(72.dp).pressable(enabled = enabled, onClick = onClick)
            .then(if (enabled) Modifier.buttonFace(true) { inks.ink } else Modifier.slab(inks)),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Image(painterResource(it), null, colorFilter = ColorFilter.tint(if (enabled) inks.paper else faint(inks))) }
        Words(words, Type.button.copy(textAlign = TextAlign.Center)) { if (enabled) inks.paper else faint(inks) }
    }
}

/**
 * The list of scans (D54): newest first, each saying how far it got and whether it was completed, with three bars for
 * its steps; a press opens it. A full-width New scan session button sits at the foot, over the list. Opening it sends nothing.
 */
@Composable
internal fun ScansScreen(source: ScanSource, car: RecorderState, scans: List<PastScan>, actions: ScreenActions) {
    val range = paperRange()
    val inks = remember(range) { Inks.awake(range) }
    val scan by source.scan.collectAsStateWithLifecycle()
    val today = remember(scans) { LocalDate.now() }
    // the scan in hand, if this run of the app has one, shows live; the rest as stored
    val rows = remember(scans, scan) {
        val live = scan.id?.takeIf { scan.running || scans.none { p -> p.info.id == it } }
        buildList {
            if (live != null) add(ScanView.live(scan, scans.firstOrNull { it.info.id == live }?.info?.engineId?.toIntOrNull(16)))
            scans.forEach { p -> add(if (p.info.id == scan.id && scan.running) ScanView.live(scan, p.info.engineId?.toIntOrNull(16)) else ScanView.past(p)) }
        }.distinctBy { it.id }
    }
    Screen(inks) {
        BackBar("Scans", "Back to the car", inks, actions::back)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = MARGIN, end = MARGIN, top = 0.dp, bottom = 72.dp + MARGIN * 2)) {
                listLead(car.connected, rows.isEmpty())?.let { lead -> item { Words(lead, Type.body, Modifier.padding(bottom = 4.dp)) { inks.soft } } }
                if (rows.isNotEmpty()) item { Spacer(Modifier.height(8.dp)); Line(inks.range.awake.ink) }
                items(rows, key = { it.id ?: "new" }) { v -> ScanRowView(v, today, inks) { actions.openScanSession(v.id, start = false) } }
            }
            BigButton(
                "New scan session", car.connected, inks, Modifier.align(Alignment.BottomCenter).padding(horizontal = MARGIN).padding(bottom = MARGIN),
                icon = R.drawable.ic_plus,
            ) { actions.openScanSession(null, start = true) }
        }
    }
}

@Composable
private fun ScanRowView(v: ScanView, today: LocalDate, inks: Inks, onOpen: () -> Unit) {
    val row = scanRow(v)
    val title = remember(v.startedAtMs, today) { scanTitle(v.startedAtMs, today) }
    Column(Modifier.fillMaxWidth().pressable(clickLabel = "open this scan", onClick = onOpen).padding(top = 14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Words(title, Type.row, Modifier.weight(1f), maxLines = 1) { inks.ink }
            Words(row.word, Type.row) { if (row.running) inks.red else inks.ink }
        }
        Words(row.line, Type.body) { inks.soft }
        Row(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 13.dp).height(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            row.bars.forEachIndexed { i, k ->
                val now = row.running && k > 0f && k < 1f
                Spacer(Modifier.weight(1f).height(4.dp).drawBehind {
                    drawRect(inks.rule)
                    drawRect(if (now) inks.red else inks.ink, size = size.copy(width = size.width * k))
                })
            }
        }
        Line(inks.range.awake.rule)
    }
}

/**
 * One scan session (D54): its date, the status and why, three numbered steps with a pause or play icon on the one being
 * run, each module of step 3 with where it is, and under them the optional long sweep. Share sits in the bar when the scan
 * is not being asked. A car the app does not know is asked its two questions before anything is sent.
 */
@Composable
internal fun ScanScreen(place: Place.Session, source: ScanSource, car: RecorderState, scans: List<PastScan>, sharing: Sharing, actions: ScreenActions) {
    val range = paperRange()
    val inks = remember(range) { Inks.awake(range) }
    val scan by source.scan.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    // a tap that has not started its scan yet: a new one, play on this one, or its long sweep
    var wanted by rememberSaveable(place) { mutableStateOf(place.start) }
    var long by rememberSaveable(place) { mutableStateOf(false) }
    var parked by rememberSaveable(place) { mutableStateOf<Boolean?>(null) }
    var engine by rememberSaveable(place) { mutableStateOf<Boolean?>(null) }
    // a new session is the scan in hand once the clerk has made it
    var made by rememberSaveable(place) { mutableStateOf<String?>(null) }
    val id = place.scan ?: made
    LaunchedEffect(scan.id, scan.running) { if (place.scan == null && scan.running && scan.id != null) made = scan.id }
    LaunchedEffect(wanted, scan) {
        val step = ScanWish.step(scan, wanted)
        wanted = step.wanted
        if (step.start) actions.startScan(null, null, id, long)
    }
    val past = scans.firstOrNull { it.info.id == id }
    val engineId = past?.engineId ?: past?.info?.engineId?.toIntOrNull(16)
    val view = when {
        id == null -> if (scan.running && place.scan == null) ScanView.live(scan, engineId) else null
        id == scan.id -> ScanView.live(scan, engineId).let { live -> if (!live.running && live.progress == null && past != null) ScanView.past(past) else live }
        past != null -> ScanView.past(past)
        else -> null
    }
    val questions = wanted && !scan.running && scan.needsAnswers
    val text = sessionText(view, scan, wanted, parked)
    val packing = sharing.packing != null
    Screen(inks) {
        BackBar(if (view?.startedAtMs != null) scanTitle(view.startedAtMs, today) else "New scan", "Back to scans", inks, actions::back) {
            if (view?.id != null && !view.running) {
                val vid = view.id
                Box(Modifier.heightIn(min = 48.dp).offset(x = 8.dp).pressable(!packing, clickLabel = "share this scan") { past?.let { actions.shareScan(it.info) } }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Words(shareWord(vid, sharing), Type.strong.copy(fontSize = 16.sp)) { if (!packing && past != null) inks.ink else inks.soft }
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = MARGIN)) {
            Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, bottom = 8.dp).heightIn(min = 50.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Words(text.status, Type.row.copy(lineHeight = 24.6.sp)) { inks.ink }
                if (text.hint.isNotEmpty()) Words(text.hint, Type.body.copy(lineHeight = 21.75.sp)) { inks.soft }
            }
            if (questions) {
                Questions(parked, engine, parked == true && engine != null, inks, { parked = it }, { engine = it }) {
                    wanted = false
                    actions.startScan(parked, engine, id, long)
                }
                return@Column
            }
            val canPlay = scan.canStart && !scan.running && view?.id != null
            val onPlayPause = { if (view?.running == true) actions.pauseScan() else { long = view?.longSweep == true && view.mainDone; wanted = true } }
            Steps(steps(view), view, canPlay, inks, onPlayPause)
            LongSweep(longText(view, scan), view, canPlay, inks, onPlayPause) { long = true; wanted = true }
        }
    }
}

@Composable
private fun Steps(lines: List<StepLine>, view: ScanView?, canPlay: Boolean, inks: Inks, onPlayPause: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 6.dp)) {
        Line(inks.range.awake.ink)
        lines.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                Mark(s, inks)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        Words(s.name, Type.row.copy(lineHeight = 22.sp), Modifier.weight(1f)) { if (s.state == StepState.WAITING) inks.soft else inks.ink }
                        if (s.state == StepState.RUNNING || s.state == StepState.PAUSED) PlayPause(view?.running == true, canPlay, inks, onPlayPause)
                    }
                    if (s.detail.isNotEmpty()) Words(s.detail, Type.body.copy(lineHeight = 21.sp), Modifier.padding(top = 2.dp)) { inks.soft }
                    s.fraction?.let { Bar(it, s.state == StepState.RUNNING, inks, Modifier.padding(top = 9.dp)) }
                    if (s.modules.isNotEmpty()) Column(Modifier.padding(top = 8.dp)) {
                        for (m in s.modules) {
                            Line(inks.range.awake.rule)
                            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                Words(m.id, Type.number.copy(fontSize = 16.sp, lineHeight = 20.sp), Modifier.padding(end = 6.dp)) { if (m.waiting) inks.soft else inks.ink }
                                Words(m.name, Type.body, Modifier.weight(1f), maxLines = 1) { inks.soft }
                                Words(m.right, Type.body) { if (m.now) inks.red else inks.soft }
                            }
                        }
                    }
                }
            }
            if (i < lines.lastIndex) Line(inks.range.awake.rule)
        }
    }
}

/** A step's round mark: its number in grey while waiting, a red ring while running, a pause sign when paused, a filled tick when done. */
@Composable
private fun Mark(s: StepLine, inks: Inks) {
    val red = s.state == StepState.RUNNING
    val filled = s.state == StepState.DONE
    Box(
        Modifier.padding(top = 1.dp).size(24.dp).then(
            if (filled) Modifier.drawBehind { drawCircle(inks.ink) }
            else Modifier.border(if (red || s.state == StepState.PAUSED) 2.dp else 1.5.dp, if (red) inks.red else if (s.state == StepState.PAUSED) inks.ink else inks.soft, CircleShape),
        ),
        contentAlignment = Alignment.Center,
    ) {
        when (s.state) {
            StepState.DONE -> Image(painterResource(R.drawable.ic_check), "done", colorFilter = ColorFilter.tint(inks.paper))
            StepState.PAUSED -> Image(painterResource(R.drawable.ic_pause), "paused", Modifier.size(10.dp), colorFilter = ColorFilter.tint(inks.ink))
            StepState.FAILED -> Words("!", Type.strong.copy(fontSize = 13.sp)) { inks.red }
            else -> Words("${s.n}", Type.strong.copy(fontSize = 13.sp, lineHeight = 13.sp)) { if (red) inks.red else inks.soft }
        }
    }
}

/** Pause while the step is asked, play when it is paused; play is greyed when the scan cannot go on now (D54). */
@Composable
private fun PlayPause(running: Boolean, canPlay: Boolean, inks: Inks, onClick: () -> Unit) {
    val enabled = running || canPlay
    // takes no more room than the title's line; the 48 dp to press reach past it
    Box(Modifier.size(32.dp, 24.dp).requiredSize(48.dp).offset(x = 8.dp).pressable(enabled, clickLabel = if (running) "pause the scan" else "go on with the scan", onClick = onClick), contentAlignment = Alignment.Center) {
        Image(
            painterResource(if (running) R.drawable.ic_pause else R.drawable.ic_play), if (running) "Pause" else "Continue",
            Modifier.alpha(if (enabled) 1f else .4f), colorFilter = ColorFilter.tint(if (enabled) inks.ink else inks.soft),
        )
    }
}

@Composable
private fun Bar(k: Float, red: Boolean, inks: Inks, modifier: Modifier = Modifier) =
    Spacer(modifier.fillMaxWidth().height(4.dp).drawBehind {
        drawRect(inks.rule)
        drawRect(if (red) inks.red else inks.ink, size = size.copy(width = size.width * k.coerceIn(0f, 1f)))
    })

/** The optional long sweep, apart under the steps (D54), with its time before it starts and a full-width outlined button. */
@Composable
private fun LongSweep(t: LongText, view: ScanView?, canPlay: Boolean, inks: Inks, onPlayPause: () -> Unit, onStart: () -> Unit) {
    if (view == null) return
    Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 22.dp)) {
        Line(inks.range.awake.ink)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Words("Long sweep", Type.row) { inks.ink }
            Words(" · ${t.word}", Type.row.copy(fontWeight = Type.medium.fontWeight), Modifier.weight(1f)) { inks.soft }
            if (t.playable) PlayPause(view.running, canPlay, inks, onPlayPause)
        }
        Words(t.text, Type.body.copy(lineHeight = 21.75.sp), Modifier.padding(top = 4.dp)) { inks.soft }
        t.fraction?.let { Bar(it, view.running, inks, Modifier.padding(top = 9.dp)) }
        if (t.button) {
            Box(
                Modifier.padding(top = 16.dp).fillMaxWidth().height(72.dp).pressable(enabled = t.startable, onClick = onStart)
                    .then(if (t.startable) Modifier.buttonFace(false) { inks.ink } else Modifier.slab(inks)),
                contentAlignment = Alignment.Center,
            ) {
                Words("Start long sweep", Type.button.copy(textAlign = TextAlign.Center)) { if (t.startable) inks.ink else faint(inks) }
            }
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
        BigButton("Start scan", startable, inks, Modifier.padding(top = 22.dp), onClick = onStart)
    }
}

@Composable
private fun Question(words: String, answer: Boolean?, inks: Inks, onAnswer: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Words(words, Type.row.copy(fontWeight = Type.medium.fontWeight), Modifier.weight(1f)) { inks.ink }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (yes in listOf(true, false)) {
            val chosen = answer == yes
            Box(
                Modifier.size(64.dp, 48.dp).semantics { selected = chosen }.pressable { onAnswer(yes) }.buttonFace(chosen) { inks.ink },
                contentAlignment = Alignment.Center,
            ) {
                Words(if (yes) "Yes" else "No", Type.strong.copy(fontSize = 16.sp)) { if (chosen) inks.paper else inks.ink }
            }
        } }
    }
    Line(inks.range.awake.rule)
}
