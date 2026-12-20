package dev.cardiag.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.PastDrive
import dev.cardiag.recording.RecorderState
import dev.cardiag.ui.engine.EngineCanvas
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RecorderCanvas
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.rememberEnginePainter
import dev.cardiag.words.Hearing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the user can ask for. */
interface ScreenActions {
    fun press(action: MainAction)
    /** Mark what was felt when the finger came down, [heldMs] ago, and listen to what the driver says about it. */
    fun markAndListen(heldMs: Long)
    fun stopRecording()
    fun endSample()
    fun share(drive: DriveInfo)
}

/** The drive being packed for sharing, and the last one that could not be. */
data class Sharing(val packing: String? = null, val failed: String? = null)

/**
 * The app's one screen, laid out as website/page.html. Grey and still until the adapter is
 * connected, then alive. The frame clock and the colours it changes are read only while drawing;
 * words are looked at five times a second, and each piece is rebuilt only when it changes itself.
 */
@Composable
fun LiveScreen(car: LiveSource, hearing: Hearing, engine: EngineState, nowMs: () -> Long, drives: List<PastDrive>, sharing: Sharing, actions: ScreenActions) {
    val state by car.state.collectAsStateWithLifecycle()
    val shown = savedBriefly(state)
    val text = ticking(200, shown) { liveText(car.carTitle, shown, car.snapshot(), engine.hot, nowMs()) }
    val range = paperRange()
    val inks = remember(range, engine) { Inks(range, engine::alive, engine::hot) }
    val pager = rememberPagerState { PAGES.size }
    RunEngine(engine)

    // the phone must not fall asleep in the middle of a drive
    Box(if (state.recording) Modifier.keepScreenOn() else Modifier) {
        // in a layer of its own, so that a warmer background does not draw the words again
        Spacer(Modifier.fillMaxSize().drawBehind { drawRect(inks.paper) })
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(text, inks, actions)
            Pages(pager, car, engine, drives, sharing, inks.range, actions, Modifier.weight(1f))
            Tabs(pager, inks)
            Numbers(text, inks)
            Message(text, inks)
            Buttons(text, Kept(state.marks, state.words, state.wordsLost, hearing), inks, actions)
        }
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

/** The car, or why there is none; and on the right whether it is being recorded. */
@Composable
private fun TopBar(text: State<LiveText>, inks: Inks, actions: ScreenActions) {
    val title by text.part { it.title }
    val recording by text.part { it.recording }
    val mark by text.part { it.mark }
    val awake by text.part { it.awake }
    val canEnd by text.part { it.sample && it.action != MainAction.MARK }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 22.dp, end = 22.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(10.dp).drawBehind {
            val color = if (mark == StatusMark.RED) inks.red else inks.ink
            val line = 1.5.dp.toPx()
            if (mark == StatusMark.EMPTY) drawRect(color, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), style = Stroke(line)) else drawRect(color)
        })
        Words(title, Type.medium, Modifier.weight(1f).padding(start = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) { if (awake) inks.ink else inks.soft }
        Words(recording, Type.medium) { if (mark == StatusMark.RED) inks.red else inks.ink }
        if (canEnd) Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 38.dp).pressable(onClick = actions::endSample), contentAlignment = Alignment.CenterEnd) {
            Words("End", Type.strong) { inks.ink }
        }
    }
}

@Composable
private fun Pages(pager: PagerState, car: LiveSource, engine: EngineState, drives: List<PastDrive>, sharing: Sharing, range: PaperRange, actions: ScreenActions, modifier: Modifier) {
    val painter = rememberEnginePainter(range, car.redLineRpm) // kept here, or every swipe would make a new one
    HorizontalPager(pager, modifier.fillMaxWidth()) { page ->
        when (page) {
            0 -> EngineCanvas(engine, painter, car, Modifier.fillMaxSize().semantics {
                contentDescription = "The engine, with its speed line below. Both turn red as it works harder."
            })
            1 -> RecorderCanvas(engine, painter, car, Modifier.fillMaxSize().semantics {
                contentDescription = "A chart recorder with one row for each type of message the car sends."
            })
            // past drives are the user's with or without the adapter, so this page never sleeps
            else -> DrivesPage(drives, sharing, remember(range) { Inks.awake(range) }, actions::share)
        }
    }
}

@Composable
private fun Tabs(pager: PagerState, inks: Inks) {
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp).selectableGroup().drawBehind {
            drawRect(inks.ink, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            // read while drawing, so the bar follows the finger and rebuilds nothing
            val at = pager.currentPage + pager.currentPageOffsetFraction
            val width = size.width / PAGES.size
            drawRect(inks.ink, Offset(width * at, size.height - 4.dp.toPx()), Size(width, 4.dp.toPx()))
        },
    ) {
        PAGES.forEachIndexed { page, name ->
            val open = pager.currentPage == page
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(open, interactionSource = null, indication = null, role = Role.Tab) { scope.launch { pager.animateScrollToPage(page) } },
                contentAlignment = Alignment.Center,
            ) { Words(name, if (open) Type.openTab else Type.tab) { if (open) inks.ink else inks.soft } }
        }
    }
}

@Composable
private fun Numbers(text: State<LiveText>, inks: Inks) {
    val numbers by text.part { it.numbers }
    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 14.dp)) {
        numbers.forEachIndexed { i, (number, unit) ->
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) {},
                horizontalAlignment = when (i) { 0 -> Alignment.Start; numbers.lastIndex -> Alignment.End; else -> Alignment.CenterHorizontally },
            ) {
                Words(number, Type.number) { if (unit == "rpm") inks.heated else inks.ink }
                Words(unit, Type.unit) { inks.soft }
            }
        }
    }
}

@Composable
private fun Message(text: State<LiveText>, inks: Inks) {
    val sentence by text.part { it.sentence }
    val detail by text.part { it.detail }
    val awake by text.part { it.awake }
    Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 14.dp).heightIn(min = 46.dp)) {
        Words(sentence, Type.strong) { if (awake) inks.ink else inks.soft }
        Words(detail, Type.body) { inks.soft }
    }
}

@Composable
private fun Buttons(text: State<LiveText>, kept: Kept, inks: Inks, actions: ScreenActions) {
    val action by text.part { it.action }
    val label by text.part { it.button }
    val awake by text.part { it.awake }
    // said only once it is really on storage
    var seen by remember { mutableStateOf(kept) }
    var news by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(kept) { news = notice(seen, kept); seen = kept; if (news != null) { delay(1_800); news = null } }
    val marking = action == MainAction.MARK
    val told = news.takeIf { marking }
    val listening = marking && kept.hearing.listening
    val heldMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val hold = if (marking) ({ actions.markAndListen(heldMs) }) else null

    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 18.dp).height(IntrinsicSize.Min)) {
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
        AnimatedVisibility(marking, enter = expandHorizontally(SLIDE), exit = shrinkHorizontally(SLIDE)) {
            Spacer(
                Modifier.padding(start = 10.dp).width(72.dp).fillMaxHeight().heightIn(min = 72.dp).pressable(onClick = actions::stopRecording).semantics { contentDescription = "Stop recording" }.drawBehind {
                    val line = 2.dp.toPx()
                    val square = 22.dp.toPx()
                    drawRoundRect(inks.ink, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(4.dp.toPx()), Stroke(line))
                    drawRect(inks.ink, Offset((size.width - square) / 2, (size.height - square) / 2), Size(square, square))
                },
            )
        }
    }
}

private val SLIDE = tween<androidx.compose.ui.unit.IntSize>(280, easing = CubicBezierEasing(.16f, 1f, .3f, 1f))
