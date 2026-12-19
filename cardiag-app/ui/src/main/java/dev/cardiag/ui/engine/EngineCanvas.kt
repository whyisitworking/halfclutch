package dev.cardiag.ui.engine

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.preferredFrameRate
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.cardiag.ui.R
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.recording.LiveSource
import dev.cardiag.ui.PaperRange
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * What moves in the drawing. Both pages share one, and it outlives the screen, so that neither a
 * swipe nor a change of theme restarts the engine.
 */
@Stable
class EngineState(private val snapshot: () -> LiveSnapshot, private val isConnected: () -> Boolean) {
    internal var latest = LiveSnapshot.Empty
        private set
    internal var connected = false
        private set
    internal var crank = .1
        private set
    /** How far the crank went in the last frame. */
    internal var turned = 0.0
        private set
    internal var timeMs = 0L
        private set
    internal var shakeX = 0f
        private set
    internal var shakeY = 0f
        private set
    internal val dots = GasDots(1)
    private val glow = Glow()
    private var seconds = 0f
    private var waking = 0f

    /** 0 asleep, 1 awake, already eased. Read it only while drawing. */
    internal var alive by mutableFloatStateOf(0f)
        private set

    /** How red everything is. Read it only while drawing. */
    internal var hot by mutableFloatStateOf(0f)
        private set

    /** Read only while drawing: a new frame redraws, and never recomposes or lays out. */
    internal var frame by mutableLongStateOf(0L)
        private set

    /** Nothing on the screen moves: asleep, and the last of the colour has gone. */
    internal val resting get() = !isConnected() && waking == 0f && hot == 0f

    /** [still] shows each moment without movement, for people who turned animations off. */
    internal fun advance(dtSeconds: Float, nowMs: Long, still: Boolean = false) {
        connected = isConnected()
        latest = if (connected) snapshot() else LiveSnapshot.Empty
        if (connected || timeMs == 0L) timeMs = nowMs // the paper stops where it was
        seconds += dtSeconds
        val goal = if (connected) 1f else 0f
        waking = if (still) goal else waking + (goal - waking) * (1 - exp(-dtSeconds * if (connected) WAKES else FALLS_ASLEEP))
        if (abs(goal - waking) < .001f) waking = goal
        alive = EngineMotion.smooth(waking)
        glow.step(if (still) 10f else dtSeconds, EngineMotion.heat(latest.effort ?: 0f))
        hot = glow.heat
        val rpm = latest.engine ?: 0f
        turned = if (still) 0.0 else dtSeconds * rpm / 60.0 / EngineMotion.SLOWED
        crank += turned
        val shake = if (connected && !still) rpm / 3500 * .35f + hot * .9f else 0f
        shakeX = sin(seconds * 97) * shake
        shakeY = cos(seconds * 83) * shake
        if (!still) dots.step(dtSeconds, rpm, latest.egr ?: 0f, crank)
        frame++
    }

    private companion object {
        const val WAKES = 2.6f
        const val FALLS_ASLEEP = 4f
    }
}

/** Moves [state] with every refresh of the screen, as fast as it goes, while the app is in front. */
@Composable
internal fun RunEngine(state: EngineState) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    LaunchedEffect(state, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val still = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            if (still) while (true) { state.advance(0f, SystemClock.elapsedRealtime(), still = true); delay(1_000) }
            // the moment a frame stands for, on the clock the recordings use: evenly spaced, unlike the moment it is worked out
            val offset = SystemClock.elapsedRealtimeNanos() - System.nanoTime()
            var last = withFrameNanos { it }
            while (true) {
                if (state.resting) delay(RESTING_MS)
                withFrameNanos { now ->
                    if (!state.resting) state.advance(((now - last) / 1e9f).coerceAtMost(.05f), (now + offset) / 1_000_000)
                    last = now
                }
            }
        }
    }
}

@Composable
internal fun rememberEnginePainter(range: PaperRange, fullRpm: Float): EnginePainter {
    val context = LocalContext.current
    val fontScale = LocalDensity.current.fontScale
    return remember(range, fullRpm, fontScale) {
        fun face(id: Int) = checkNotNull(ResourcesCompat.getFont(context, id))
        EnginePainter(range, face(R.font.barlow_medium), face(R.font.barlow_semibold), face(R.font.barlow_condensed_medium), fontScale.coerceIn(1f, 1.25f), fullRpm)
    }
}

/** The moving engine with its speed line below. */
@Composable
internal fun EngineCanvas(state: EngineState, painter: EnginePainter, car: LiveSource, modifier: Modifier = Modifier) {
    Canvas(modifier.preferredFrameRate(FRAMES_PER_SECOND)) {
        inDrawingUnits(state, painter) { canvas, leftEdge ->
            painter.engine(canvas, state.latest, state.crank, state.turned, state.shakeX, state.shakeY, state.dots, state.hot, leftEdge, state.connected)
            painter.speedLine(canvas, state.latest, car.history, state.timeMs, car.flags(), state.hot, state.connected)
        }
    }
}

@Composable
internal fun RecorderCanvas(state: EngineState, painter: EnginePainter, car: LiveSource, modifier: Modifier = Modifier) {
    Canvas(modifier.preferredFrameRate(FRAMES_PER_SECOND)) {
        inDrawingUnits(state, painter) { canvas, _ -> painter.recorder(canvas, car.strip, car.history, state.timeMs, car.flags(), state.connected) }
    }
}

/** Fits the 390 x 500 drawing to the space there is, in the middle. */
private inline fun DrawScope.inDrawingUnits(state: EngineState, painter: EnginePainter, draw: (android.graphics.Canvas, Float) -> Unit) {
    state.frame // read here, so that a new frame draws again
    val scale = min(size.width / EnginePainter.WIDTH, size.height / EnginePainter.HEIGHT)
    val shift = (size.width - EnginePainter.WIDTH * scale) / 2
    drawIntoCanvas {
        val canvas = it.nativeCanvas
        canvas.save()
        canvas.translate(shift, 0f)
        canvas.scale(scale, scale)
        painter.prepare(scale)
        painter.dress(state.alive, state.hot)
        draw(canvas, -shift / scale)
        canvas.restore()
    }
}

private const val FRAMES_PER_SECOND = 120f
private const val RESTING_MS = 200L
