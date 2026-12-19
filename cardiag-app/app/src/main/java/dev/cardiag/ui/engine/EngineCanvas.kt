package dev.cardiag.ui.engine

import dev.cardiag.live.LineHistory
import dev.cardiag.live.Flag
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.cardiag.R
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.ui.LocalPaper
import dev.cardiag.live.RecorderStrip
import kotlinx.coroutines.delay
import kotlin.math.min

/** What moves in the drawing. One is shared by both pages, so swiping never restarts the engine. */
@Stable
class EngineState(private val snapshot: () -> LiveSnapshot, private val nowMs: () -> Long) {
    internal var latest: LiveSnapshot = LiveSnapshot.Empty
        private set
    internal var crank = .05
        private set
    internal var timeMs = 0L
        private set
    internal val dots = GasDots(1)

    /** Read only while drawing: a new frame redraws, and never recomposes or lays out. */
    internal var frame by mutableLongStateOf(0L)
        private set

    fun advance(dtSeconds: Float) {
        latest = snapshot()
        timeMs = nowMs()
        val rpm = latest.engineRpm ?: 0f
        crank += dtSeconds * rpm / 60 / EngineMotion.SLOWED
        dots.step(dtSeconds, rpm, latest.egr ?: 0f, crank)
        val turning = rpm >= GasDots.RUNNING
        if (turning || wasTurning || paperMoves) frame++
        wasTurning = turning
    }

    private var wasTurning = true

    /** The recorder paper is on screen, so there is something to draw even with the engine off. */
    var paperMoves = true

    internal val moving get() = wasTurning || paperMoves
}

/**
 * Moves [state] at most 60 times a second, only while the app is in front, and looks only now and
 * then when nothing in the drawing moves.
 */
@Composable
fun RunEngine(state: EngineState) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    LaunchedEffect(state, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val still = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            if (still) while (true) { state.advance(0f); delay(1_000) }
            var last = withFrameNanos { it }
            while (true) {
                if (!state.moving) { delay(IDLE_MS); state.advance(0f) }
                withFrameNanos { now ->
                    if (now - last >= FRAME_NANOS) {
                        state.advance(((now - last) / 1e9f).coerceAtMost(.05f))
                        last = now
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberPainter(): EnginePainter {
    val context = LocalContext.current
    val colors = LocalPaper.current
    val fontScale = LocalDensity.current.fontScale
    return remember(colors, fontScale) {
        fun face(id: Int) = ResourcesCompat.getFont(context, id)!!
        EnginePainter(colors, face(R.font.barlow_medium), face(R.font.barlow_semibold), face(R.font.barlow_condensed_medium), fontScale.coerceIn(1f, 1.25f))
    }
}

/** The moving engine, with the speed line below it when [withLine]. */
@Composable
fun EngineCanvas(state: EngineState, history: LineHistory, flags: () -> List<Flag>, modifier: Modifier = Modifier, withLine: Boolean = true) {
    val painter = rememberPainter()
    // the screen need not refresh faster than the drawing changes; a finger still gets its full rate
    Canvas(modifier.preferredFrameRate(60f)) {
        state.frame
        val height = if (withLine) EnginePainter.HEIGHT else ENGINE_ONLY_HEIGHT
        val scale = min(size.width / EnginePainter.WIDTH, size.height / height)
        val shift = (size.width - EnginePainter.WIDTH * scale) / 2
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.translate(shift, 0f)
            canvas.scale(scale, scale)
            painter.prepare(scale)
            painter.engine(canvas, state.latest, state.crank, state.dots, leftEdge = -shift / scale)
            if (withLine) painter.speedLine(canvas, state.latest, history, state.timeMs, flags())
            canvas.restore()
        }
    }
}

@Composable
fun RecorderCanvas(state: EngineState, strip: RecorderStrip, history: LineHistory, flags: () -> List<Flag>, modifier: Modifier = Modifier) {
    val painter = rememberPainter()
    Canvas(modifier.preferredFrameRate(60f)) {
        state.frame
        val scale = min(size.width / EnginePainter.WIDTH, size.height / EnginePainter.HEIGHT)
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.translate((size.width - EnginePainter.WIDTH * scale) / 2, 0f)
            canvas.scale(scale, scale)
            painter.prepare(scale)
            painter.recorder(canvas, strip, history, state.timeMs, flags())
            canvas.restore()
        }
    }
}

private const val ENGINE_ONLY_HEIGHT = 342f
private const val IDLE_MS = 200L
private const val FRAME_NANOS = 15_500_000L
