package dev.cardiag.ui.engine

import dev.cardiag.live.RUNNING_RPM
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
import dev.cardiag.live.Flag
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RecorderStrip
import dev.cardiag.ui.LocalPaperRange
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** What moves in the drawing. Both pages share it, so swiping never restarts the engine. */
@Stable
class EngineState(private val snapshot: () -> LiveSnapshot, private val nowMs: () -> Long) {
    internal var latest: LiveSnapshot = LiveSnapshot.Empty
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

    /** Connected: the screen comes alive. Otherwise it falls asleep. */
    var connected = false

    /** 0 asleep, 1 awake, already eased. Read it only while drawing, or the whole screen is rebuilt each frame. */
    var alive by mutableFloatStateOf(0f)
        private set
    private var waking = 0f

    /** How red everything is. Read it only while drawing. */
    var hot by mutableFloatStateOf(0f)
        private set

    /** Read only while drawing: a new frame redraws, and never recomposes or lays out. */
    internal var frame by mutableLongStateOf(0L)
        private set

    /** [still] shows each moment without movement, for people who turned animations off. */
    fun advance(dtSeconds: Float, still: Boolean = false) {
        latest = snapshot()
        timeMs = nowMs()
        seconds += dtSeconds
        waking = if (still) (if (connected) 1f else 0f) else waking + ((if (connected) 1f else 0f) - waking) * (1 - exp(-dtSeconds * if (connected) 2.6f else 4f))
        if (waking > .999f) waking = 1f
        if (waking < .001f) waking = 0f
        alive = EngineMotion.smooth(waking)
        val rpm = latest.engine?.value ?: 0f
        glow.step(if (still) 10f else dtSeconds, EngineMotion.heat(latest.effort?.value ?: 0f))
        hot = glow.heat
        turned = if (still) 0.0 else dtSeconds * rpm / 60.0 / EngineMotion.SLOWED
        crank += turned
        val shake = if (connected && !still && rpm >= RUNNING_RPM) rpm / 3500 * .35f + hot * .9f else 0f
        shakeX = sin(seconds * 97) * shake
        shakeY = cos(seconds * 83) * shake
        if (!still) dots.step(dtSeconds, rpm, latest.egr ?: 0f, crank)
        frame++
    }

    /** Nothing on the screen moves: asleep, and the last of the colour has gone. */
    internal val resting get() = !connected && waking == 0f && hot == 0f
}

/** Moves [state] with every refresh of the screen, as fast as it goes, while the app is in front. */
@Composable
fun RunEngine(state: EngineState) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    LaunchedEffect(state, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val still = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            if (still) while (true) { state.advance(0f, still = true); delay(1_000) }
            var last = withFrameNanos { it }
            while (true) {
                if (state.resting) delay(RESTING_MS)
                withFrameNanos { now ->
                    if (!state.resting) state.advance(((now - last) / 1e9f).coerceAtMost(.05f))
                    last = now
                }
            }
        }
    }
}

@Composable
private fun rememberPainter(): EnginePainter {
    val context = LocalContext.current
    val range = LocalPaperRange.current
    val fontScale = LocalDensity.current.fontScale
    return remember(range, fontScale) {
        fun face(id: Int) = ResourcesCompat.getFont(context, id)!!
        EnginePainter(range, face(R.font.barlow_medium), face(R.font.barlow_semibold), face(R.font.barlow_condensed_medium), fontScale.coerceIn(1f, 1.25f))
    }
}

/** The moving engine with its speed line below. */
@Composable
fun EngineCanvas(state: EngineState, history: LineHistory, flags: () -> List<Flag>, modifier: Modifier = Modifier) {
    val painter = rememberPainter()
    Canvas(modifier.preferredFrameRate(FRAMES_PER_SECOND)) {
        inDrawingUnits(state, painter) { canvas, leftEdge ->
            painter.engine(canvas, state.latest, state.crank, state.turned, state.shakeX, state.shakeY, state.dots, state.hot, leftEdge)
            painter.speedLine(canvas, state.latest, history, state.timeMs, flags(), state.hot)
        }
    }
}

@Composable
fun RecorderCanvas(state: EngineState, strip: RecorderStrip, history: LineHistory, flags: () -> List<Flag>, modifier: Modifier = Modifier) {
    val painter = rememberPainter()
    Canvas(modifier.preferredFrameRate(FRAMES_PER_SECOND)) {
        inDrawingUnits(state, painter) { canvas, _ -> painter.recorder(canvas, strip, history, state.timeMs, flags()) }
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
