package dev.cardiag.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.RecorderState
import dev.cardiag.ui.engine.EngineCanvas
import dev.cardiag.ui.engine.EnginePainter
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RecorderCanvas
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The app's one screen, laid out as website/page.html. Grey and still until the adapter is
 * connected, then alive. [onEndSample] leaves the sample drive; [sharing] is the drive being packed.
 */
@Composable
fun LiveScreen(
    car: LiveSource, engine: EngineState, nowMs: () -> Long, drives: List<PastDrive>, onAction: (MainAction) -> Unit, onStop: () -> Unit, onEndSample: () -> Unit,
    sharing: String?, onShare: (DriveInfo) -> Unit,
) {
    val paper = LocalPaper.current
    val range = LocalPaperRange.current
    val state by car.state.collectAsStateWithLifecycle()
    val shown = savedBriefly(state)
    // the words change a few times a second at most; only the drawing follows every frame
    val text by ticking(200, shown) { liveText(car.carTitle, shown, car.snapshot(), nowMs()) }
    val pager = rememberPagerState { PAGES.size }

    // the whole paper warms with the engine: read while drawing, so it never rebuilds the screen
    // the phone must not fall asleep in the middle of a drive
    val awake = if (state.recording) Modifier.keepScreenOn() else Modifier
    Column(awake.fillMaxSize().drawBehind { drawRect(EnginePainter.warmPaper(range, engine.alive, engine.hot)) }.safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            val mark = when { state.recording && !state.paused -> paper.red; text.awake -> paper.ink; else -> null }
            StatusMark(text.title, mark, if (text.awake) paper.ink else paper.soft, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
            Text(text.recording, color = if (state.recording) paper.red else paper.ink, style = Body.copy(fontWeight = FontWeight.Medium))
            if (text.sample && !state.recording) {
                Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onEndSample).padding(start = 16.dp), contentAlignment = Alignment.Center) {
                    Text("End", color = paper.ink, style = Strong)
                }
            }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { page ->
            when (page) {
                0 -> EngineCanvas(engine, car.history, car::flags, Modifier.fillMaxSize().semantics {
                    contentDescription = "The engine, with its speed line below. Both turn red as it works harder."
                })
                1 -> RecorderCanvas(engine, car.strip, car.history, car::flags, Modifier.fillMaxSize().semantics {
                    contentDescription = "A chart recorder with one row for each type of message the car sends."
                })
                // past drives are the user's with or without the adapter, so this page never sleeps
                else -> CompositionLocalProvider(LocalPaper provides range.awake) { DrivesPage(drives, sharing, onShare) }
            }
        }
        Tabs(pager)
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 14.dp)) {
            text.numbers.forEachIndexed { i, (number, unit) ->
                Column(
                    Modifier.weight(1f).semantics(mergeDescendants = true) {},
                    horizontalAlignment = when (i) { 0 -> Alignment.Start; text.numbers.lastIndex -> Alignment.End; else -> Alignment.CenterHorizontally },
                ) {
                    val reddens = i == 0 && unit == "rpm"
                    BasicText(number, style = Number, color = { if (reddens) paper.heat(engine.hot) else paper.ink })
                    Text(unit, color = paper.soft, style = Unit14)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 14.dp).heightIn(min = 46.dp)) {
            Text(text.sentence, color = if (text.awake) paper.ink else paper.soft, style = Strong)
            Text(text.detail, color = paper.soft, style = Body)
        }
        Buttons(text, state.marks, onAction, onStop)
    }
}

private val PAGES = listOf("Engine", "Recorder", "Drives")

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

@Composable
private fun Tabs(pager: PagerState) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp).selectableGroup().drawBehind {
            drawRect(paper.ink, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            // read while drawing, so the bar follows the finger without recomposing
            val at = pager.currentPage + pager.currentPageOffsetFraction
            val width = size.width / PAGES.size
            drawRect(paper.ink, Offset(width * at, size.height - 3.dp.toPx()), Size(width, 4.dp.toPx()))
        },
    ) {
        PAGES.forEachIndexed { page, name ->
            val selected = pager.currentPage == page
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).selectable(selected, role = Role.Tab) { scope.launch { pager.animateScrollToPage(page) } },
                contentAlignment = Alignment.Center,
            ) { Text(name, color = if (selected) paper.ink else paper.soft, style = Tab16.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)) }
        }
    }
}

@Composable
private fun Buttons(text: LiveText, marks: Int, onAction: (MainAction) -> Unit, onStop: () -> Unit) {
    val paper = LocalPaper.current
    // said only once the mark is really on storage
    var shownMarks by remember { mutableIntStateOf(marks) }
    var justMarked by remember { mutableStateOf(false) }
    LaunchedEffect(marks) { val more = marks > shownMarks; shownMarks = marks; if (more) { justMarked = true; delay(1_800); justMarked = false } }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 18.dp).height(72.dp)) {
        val look = if (text.awake) Modifier.background(paper.ink) else Modifier.border(2.dp, paper.soft, Square)
        Row(
            Modifier.weight(1f).fillMaxHeight().clip(Square).then(look).clickable(role = Role.Button) { onAction(text.action) },
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (text.action == MainAction.RECORD) Box(Modifier.size(18.dp).clip(CircleShape).background(paper.red))
            val label = if (text.action == MainAction.MARK && justMarked) "Moment saved" else text.button
            AnimatedContent(label, transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(80)) using SizeTransform(clip = false) }, label = "main button") {
                Text(it, Modifier.semantics { if (it == "Moment saved") liveRegion = LiveRegionMode.Polite }, color = if (text.awake) paper.paper else paper.soft, style = Button20)
            }
        }
        AnimatedVisibility(text.stopVisible, enter = expandHorizontally(tween(280)) + fadeIn(), exit = shrinkHorizontally(tween(200)) + fadeOut()) {
            Box(
                Modifier.padding(start = 10.dp).size(72.dp).clip(Square).border(2.dp, paper.ink, Square)
                    .clickable(role = Role.Button, onClick = onStop).semantics { contentDescription = "Stop recording" },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(22.dp).background(paper.ink)) }
        }
    }
}
