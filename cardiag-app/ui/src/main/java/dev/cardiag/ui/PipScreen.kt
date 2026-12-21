package dev.cardiag.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachState
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.inDrawingUnits
import dev.cardiag.ui.engine.rememberEnginePainter
import kotlinx.coroutines.flow.StateFlow
import java.text.NumberFormat

/**
 * Cardiag in a small window over another app (version B of the drawings): the engine line, red with
 * effort underneath, rpm and effort along the top, and the coach's speaker on the right. The coach's
 * flags are outlined and say nothing. It keeps moving while another app is in front.
 */
@Composable
fun PipScreen(engine: EngineState, coach: StateFlow<CoachState>) {
    val range = paperRange()
    val inks = remember(range, engine) { Inks(range, engine::alive, engine::hot) }
    RunEngine(engine, runsWhen = Lifecycle.State.STARTED)
    val painter = rememberEnginePainter(range, engine.car.redLineRpm)
    val number = remember { NumberFormat.getIntegerInstance() }
    val shown by ticking(200, engine) { engine.connected to pipReadout(engine.latest, engine.connected, number) }
    val state by coach.collectAsStateWithLifecycle()
    // CardiagScreen, which keeps the screen on, is gone while the window shows
    Box(Modifier.fillMaxSize().then(if (shown.first) Modifier.keepScreenOn() else Modifier).drawBehind { drawRect(inks.paper) }) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                shown.second.forEach { (number, unit) ->
                    Row(Modifier.padding(end = 10.dp).semantics(mergeDescendants = true) {}) {
                        Words(number, NUMBER, Modifier.alignByBaseline()) { inks.ink }
                        Words(unit, UNIT, Modifier.alignByBaseline().padding(start = 3.dp)) { inks.soft }
                    }
                }
                Spacer(Modifier.weight(1f))
                Speaker(state, shown.first, inks, size = 16.dp)
            }
            Canvas(Modifier.fillMaxWidth().weight(1f).semantics { contentDescription = "Engine speed, red as it works harder." }) {
                inDrawingUnits(engine, painter, compact = true, margin = 10.dp) { canvas ->
                    painter.speedLine(canvas, engine.latest, engine.car.history, engine.timeMs, engine.car.flags(), engine.hot, engine.connected)
                }
            }
        }
    }
}

private val NUMBER = Type.number.copy(fontSize = 18.sp, lineHeight = 18.sp)
private val UNIT = Type.unit.copy(fontSize = 11.sp, lineHeight = 11.sp)
