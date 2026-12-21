package dev.cardiag.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.cardiag.live.Instruments
import dev.cardiag.ui.engine.EngineCanvas
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.rememberEnginePainter

/**
 * What the live car and a past drive have in common: the engine with its speed line, the numbers
 * and the sentence. What stands above and below them is the caller's. The frame clock and the
 * colours it changes are read only while drawing; words are looked at five times a second, and each
 * piece is rebuilt only when it changes itself.
 */
@Composable
internal fun CarScreen(
    car: Instruments,
    engine: EngineState,
    readout: State<Readout>,
    top: @Composable (Inks) -> Unit,
    bottom: @Composable (Inks) -> Unit,
) {
    val range = paperRange()
    val inks = remember(range, engine) { Inks(range, engine::alive, engine::hot) }
    RunEngine(engine)
    Screen(inks) {
        top(inks)
        EngineCanvas(engine, rememberEnginePainter(range, car.redLineRpm), car, Modifier.fillMaxWidth().weight(1f).semantics {
            contentDescription = "The engine, with its speed line below. Both turn red as it works harder."
        })
        Numbers(readout, inks)
        Message(readout, inks)
        bottom(inks)
    }
}

/** A whole screen on its paper, inside the parts of the phone that may be drawn on. */
@Composable
internal fun Screen(inks: Inks, content: @Composable ColumnScope.() -> Unit) = Box {
    // in a layer of its own, so that a warmer background does not draw the words again
    Spacer(Modifier.fillMaxSize().drawBehind { drawRect(inks.paper) })
    Column(Modifier.fillMaxSize().safeDrawingPadding(), content = content)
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

/** A top bar that leads one step back: the arrow, a [title], and on the right whatever [end] adds. */
@Composable
internal fun BackBar(title: String, backLabel: String, inks: Inks, onBack: () -> Unit, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().topBar(), verticalAlignment = Alignment.CenterVertically) {
        // the arrow's tip lines up with everything below it, and can be pressed well around it
        Box(Modifier.width(36.dp).height(38.dp).requiredSize(48.dp).offset(x = (-9).dp).pressable(onClick = onBack), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_back), backLabel, colorFilter = ColorFilter.tint(inks.range.awake.ink))
        }
        Words(title, Type.row, Modifier.weight(1f), maxLines = 1) { inks.ink }
        end()
    }
}

/** Where everything on the screen starts and ends. */
internal val MARGIN = 22.dp

/** The bar at the top of every screen: always as high, so that what is below it stands in the same place. */
internal fun Modifier.topBar() = heightIn(min = 60.dp).padding(start = MARGIN, end = MARGIN, top = 14.dp, bottom = 8.dp)
