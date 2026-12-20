package dev.cardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.cardiag.live.Instruments
import dev.cardiag.ui.engine.EngineCanvas
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RecorderCanvas
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.rememberEnginePainter
import kotlinx.coroutines.launch

/**
 * What the live car and a past drive have in common: the pages with the engine and the recorder,
 * the tabs, the numbers and the sentence. What stands above and below them is the caller's, and so
 * is a page with [drives], if there is one. The frame clock and the colours it changes are read only
 * while drawing; words are looked at five times a second, and each piece is rebuilt only when it
 * changes itself.
 */
@Composable
internal fun CarScreen(
    car: Instruments,
    engine: EngineState,
    readout: State<Readout>,
    top: @Composable (Inks) -> Unit,
    bottom: @Composable (Inks) -> Unit,
    drives: (@Composable (PaperRange) -> Unit)? = null,
) {
    val range = paperRange()
    val inks = remember(range, engine) { Inks(range, engine::alive, engine::hot) }
    val names = if (drives == null) listOf("Engine", "Recorder") else listOf("Engine", "Recorder", "Drives")
    val pager = rememberPagerState { names.size }
    RunEngine(engine)

    Box {
        // in a layer of its own, so that a warmer background does not draw the words again
        Spacer(Modifier.fillMaxSize().drawBehind { drawRect(inks.paper) })
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            top(inks)
            Pages(pager, car, engine, range, drives, Modifier.weight(1f))
            Tabs(pager, names, inks)
            Numbers(readout, inks)
            Message(readout, inks)
            bottom(inks)
        }
    }
}

@Composable
private fun Pages(pager: PagerState, car: Instruments, engine: EngineState, range: PaperRange, drives: (@Composable (PaperRange) -> Unit)?, modifier: Modifier) {
    val painter = rememberEnginePainter(range, car.redLineRpm) // kept here, or every swipe would make a new one
    HorizontalPager(pager, modifier.fillMaxWidth()) { page ->
        when (page) {
            0 -> EngineCanvas(engine, painter, car, Modifier.fillMaxSize().semantics {
                contentDescription = "The engine, with its speed line below. Both turn red as it works harder."
            })
            1 -> RecorderCanvas(engine, painter, car, Modifier.fillMaxSize().semantics {
                contentDescription = "A chart recorder with one row for each type of message the car sends."
            })
            else -> drives?.invoke(range)
        }
    }
}

@Composable
private fun Tabs(pager: PagerState, names: List<String>, inks: Inks) {
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MARGIN).selectableGroup().drawBehind {
            drawRect(inks.ink, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            // read while drawing, so the bar follows the finger and rebuilds nothing
            val at = pager.currentPage + pager.currentPageOffsetFraction
            val width = size.width / names.size
            drawRect(inks.ink, Offset(width * at, size.height - 4.dp.toPx()), Size(width, 4.dp.toPx()))
        },
    ) {
        names.forEachIndexed { page, name ->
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
private fun Numbers(readout: State<Readout>, inks: Inks) {
    val numbers by readout.part { it.numbers }
    Row(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 12.dp)) {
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

/** One sentence, and a second line when there is something to do. It takes the same room either way, so nothing else moves. */
@Composable
private fun Message(readout: State<Readout>, inks: Inks) {
    val sentence by readout.part { it.sentence }
    val detail by readout.part { it.detail }
    val awake by readout.part { it.awake }
    Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 10.dp, bottom = 12.dp).heightIn(min = 46.dp), Arrangement.Center) {
        Words(sentence, Type.strong) { if (awake) inks.ink else inks.soft }
        if (detail.isNotEmpty()) Words(detail, Type.body) { inks.soft }
    }
}

/** Where everything on the screen starts and ends. */
internal val MARGIN = 22.dp

/** The bar at the top of every screen: always as high, so that what is below it stands in the same place. */
internal fun Modifier.topBar() = heightIn(min = 60.dp).padding(start = MARGIN, end = MARGIN, top = 14.dp, bottom = 8.dp)
