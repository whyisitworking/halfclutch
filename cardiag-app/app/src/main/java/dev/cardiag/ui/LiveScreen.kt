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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.app.Link
import dev.cardiag.app.Recorder
import dev.cardiag.app.RecorderState
import dev.cardiag.ui.engine.EngineCanvas
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RecorderCanvas
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The approved live screen. [onRecord] lets the app ask for permissions first. */
@Composable
fun LiveScreen(recorder: Recorder, engine: EngineState, nowMs: () -> Long, onRecord: () -> Unit) {
    val paper = LocalPaper.current
    val state by recorder.state.collectAsStateWithLifecycle()
    val shown = savedBriefly(state)
    // the words change a few times a second at most; only the drawing follows every frame
    val text by produceState(liveText(shown, recorder.snapshot(), nowMs()), shown) {
        while (true) { value = liveText(shown, recorder.snapshot(), nowMs()); delay(200) }
    }
    val pager = rememberPagerState(initialPage = if ((recorder.snapshot().engineRpm ?: 0f) > RUNNING_RPM) ENGINE else RECORDER) { 2 }
    var touched by rememberSaveable { mutableStateOf(false) }
    MoveToEngineOnce(recorder, pager, state, touched)
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    if (dragged) touched = true

    Column(Modifier.fillMaxSize().paperBackground().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusMark(text.status, if (state.recording && !state.paused) paper.red else null, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
            if (text.demo) Text("Demo", Modifier.padding(end = if (text.clock.isEmpty()) 0.dp else 14.dp), color = paper.ink, style = Small.copy(fontWeight = FontWeight.SemiBold))
            Text(text.clock, color = paper.ink, style = Small.copy(fontWeight = FontWeight.Medium))
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { page ->
            if (page == ENGINE) EngineCanvas(engine, recorder.history, recorder::flags, Modifier.fillMaxSize().semantics {
                contentDescription = "The engine moving, with its speed line below. Both turn red as the engine works harder."
            }) else RecorderCanvas(engine, recorder.strip, recorder.history, recorder::flags, Modifier.fillMaxSize().semantics {
                contentDescription = "A chart recorder with one row for each type of message the car sends."
            })
        }
        Tabs(pager) { touched = true }
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            text.numbers.forEachIndexed { i, (number, unit) ->
                Column(
                    Modifier.semantics(mergeDescendants = true) {},
                    horizontalAlignment = when (i) { 0 -> Alignment.Start; text.numbers.lastIndex -> Alignment.End; else -> Alignment.CenterHorizontally },
                ) {
                    Text(number, color = paper.ink, style = Number)
                    Text(unit, color = paper.soft, style = Small.copy(fontSize = 14.sp, lineHeight = 18.sp))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp).heightIn(min = 46.dp)) {
            Text(text.sentence, color = paper.ink, style = Strong)
            Text(text.detail, color = paper.soft, style = Body)
        }
        Buttons(text, onRecord, recorder::mark, recorder::stop)
    }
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

/** The recorder shows first; when the engine starts, the app turns to it, unless the user chose a page. */
@Composable
private fun MoveToEngineOnce(recorder: Recorder, pager: PagerState, state: RecorderState, touched: Boolean) {
    LaunchedEffect(touched, state.link) {
        if (touched || state.link != Link.LISTENING) return@LaunchedEffect
        while ((recorder.snapshot().engineRpm ?: 0f) <= RUNNING_RPM) delay(200)
        if (pager.currentPage != ENGINE) pager.animateScrollToPage(ENGINE, animationSpec = tween(650))
    }
}

@Composable
private fun Tabs(pager: PagerState, onTouch: () -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp).selectableGroup().drawBehind {
            drawRect(paper.ink, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            // read while drawing, so the bar follows the finger without recomposing
            val at = pager.currentPage + pager.currentPageOffsetFraction
            drawRect(paper.ink, Offset(size.width / 2 * at, size.height - 4.dp.toPx()), Size(size.width / 2, 4.dp.toPx()))
        },
    ) {
        listOf("Engine", "Recorder").forEachIndexed { page, name ->
            val selected = pager.currentPage == page
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).selectable(selected, role = Role.Tab) {
                    onTouch()
                    scope.launch { pager.animateScrollToPage(page) }
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(name, color = if (selected) paper.ink else paper.soft, style = Body.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium))
            }
        }
    }
}

@Composable
private fun Buttons(text: LiveText, onRecord: () -> Unit, onMark: () -> Unit, onStop: () -> Unit) {
    val paper = LocalPaper.current
    var marks by remember { mutableIntStateOf(0) }
    var justMarked by remember { mutableStateOf(false) }
    LaunchedEffect(marks) { if (marks > 0) { justMarked = true; delay(1_800); justMarked = false } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp).height(72.dp)) {
        InkButton(onClick = { if (text.stopVisible) { onMark(); marks++ } else onRecord() }, Modifier.weight(1f).fillMaxHeight()) {
            if (!text.stopVisible) {
                Box(Modifier.size(18.dp).clip(CircleShape).background(paper.red))
                Spacer(Modifier.width(12.dp))
            }
            AnimatedContent(if (text.stopVisible && justMarked) "Moment saved" else text.mainButton, transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(80)) using SizeTransform(clip = false) }, label = "main button") {
                Box(Modifier.semantics { if (it == "Moment saved") liveRegion = LiveRegionMode.Polite }) { ButtonText(it) }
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

private const val ENGINE = 0
private const val RECORDER = 1
