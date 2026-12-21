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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachState
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.ui.engine.EnginePainter
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.rememberEnginePainter
import kotlinx.coroutines.flow.StateFlow
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** The two numbers along the top of the small window: rpm and effort, as number and unit. Dashes without the car. */
internal fun pipReadout(s: LiveSnapshot, connected: Boolean, locale: Locale = Locale.getDefault()): List<Pair<String, String>> {
    val number = NumberFormat.getIntegerInstance(locale)
    return listOf(
        (s.engine?.takeIf { connected }?.let { number.format((it / 10).roundToInt() * 10) } ?: "–") to "rpm",
        (s.effort?.takeIf { connected }?.let { "${(it * 100).roundToInt()}" } ?: "–") to "% effort",
    )
}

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
    val shown by ticking(200, engine) { engine.connected to pipReadout(engine.latest, engine.connected) }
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
                engine.frame // read here, so that a new frame draws again
                val scale = size.height / (EnginePainter.HEIGHT - EnginePainter.LAYER_TOP)
                val inset = 10.dp.toPx()
                drawIntoCanvas {
                    val canvas = it.nativeCanvas
                    canvas.save()
                    canvas.scale(scale, scale)
                    canvas.translate(0f, -EnginePainter.LAYER_TOP)
                    painter.prepare(scale, marginAt = inset / scale, penAt = (size.width - inset) / scale, edgeAt = 0f)
                    painter.dress(engine.alive, engine.hot)
                    painter.speedLine(canvas, engine.latest, engine.car.history, engine.timeMs, engine.car.flags(), engine.hot, engine.connected, compact = true)
                    canvas.restore()
                }
            }
        }
    }
}

private val NUMBER = Type.number.copy(fontSize = 18.sp, lineHeight = 18.sp)
private val UNIT = Type.unit.copy(fontSize = 11.sp, lineHeight = 11.sp)
