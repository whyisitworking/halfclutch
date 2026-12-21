package dev.cardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.cardiag.ui.engine.EngineCanvas
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.rememberEnginePainter

/**
 * What the live car and a past drive have in common: the engine with its speed line, the numbers
 * and the sentence. What stands above and below them is the caller's, and it may put something
 * else in the sentence's place with [message]. The frame clock and the
 * colours it changes are read only while drawing; words are looked at five times a second, and each
 * piece is rebuilt only when it changes itself.
 */
@Composable
internal fun CarScreen(
    engine: EngineState,
    readout: State<Readout>,
    top: @Composable (Inks) -> Unit,
    bottom: @Composable (Inks) -> Unit,
    message: @Composable (Inks) -> Unit = { Message(readout, it) },
) {
    val range = paperRange()
    val inks = remember(range, engine) { Inks(range, engine::alive, engine::hot) }
    RunEngine(engine)
    Screen(inks) {
        top(inks)
        EngineCanvas(engine, rememberEnginePainter(range, engine.car.redLineRpm), Modifier.fillMaxWidth().weight(1f).semantics {
            contentDescription = "The engine, with its speed line below. Both turn red as it works harder."
        })
        Numbers(readout, inks)
        message(inks)
        bottom(inks)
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
internal fun Message(readout: State<Readout>, inks: Inks) {
    val sentence by readout.part { it.sentence }
    val detail by readout.part { it.detail }
    val awake by readout.part { it.awake }
    Column(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, top = 10.dp, bottom = 12.dp).heightIn(min = 46.dp), Arrangement.Center) {
        Words(sentence, Type.strong) { if (awake) inks.ink else inks.soft }
        if (detail.isNotEmpty()) Words(detail, Type.body) { inks.soft }
    }
}
