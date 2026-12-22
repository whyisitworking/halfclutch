package dev.cardiag.ui.engine

import android.content.Context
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
import dev.cardiag.live.Instruments
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.ui.MARGIN
import dev.cardiag.ui.PaperColors
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * What moves in the drawing of [car], live or past. It outlives the screen, so that a change of
 * theme does not restart the engine. [momentAt] turns the time of a frame into the moment to show:
 * the same for a live car, a place in the drive for a past one. While that moment stands still, so
 * does everything, unless it [isWaiting] to be read.
 */
@Stable
class EngineState(
    internal val car: Instruments,
    private val isConnected: () -> Boolean = { true },
    private val momentAt: (frameMs: Long) -> Long = { it },
    private val isWaiting: () -> Boolean = { false },
) {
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
    internal val cylinders = Cylinders(car.firingOrder).also {
        require(it.count == GasDots.CYLINDER_X.size) { "the engine is drawn with ${GasDots.CYLINDER_X.size} cylinders, not ${it.count}" }
    }
    internal val dots = GasDots(1, cylinders)
    private val glow = Glow()
    private var seconds = 0f
    private var waking = 0f
    private var waited = false

    /** 0 without the car, 1 with it, already eased: the engine fades in with the connection. Read it only while drawing. */
    internal var alive by mutableFloatStateOf(0f)
        private set

    /** How red everything is. Read it only while drawing. */
    internal var hot by mutableFloatStateOf(0f)
        private set

    /** Read only while drawing: a new frame redraws, and never recomposes or lays out. */
    internal var frame by mutableLongStateOf(0L)
        private set

    /** The moment being shown, as something that can be followed. */
    internal val momentMs: Long get() { frame; return timeMs }

    /** Nothing on the screen moved in the last [advance]: not connected or paused, and the colours have settled. */
    internal var resting = false
        private set

    /** [still] shows each moment without movement, for people who turned animations off. */
    internal fun advance(dtSeconds: Float, frameMs: Long, still: Boolean = false) {
        val moment = momentAt(frameMs)
        val before = latest
        val waitedBefore = waited // what came last must still be drawn once
        waited = isWaiting()
        connected = isConnected()
        latest = if (connected) car.snapshot() else LiveSnapshot.Empty
        val moves = connected && moment != timeMs
        if (connected || timeMs == 0L) timeMs = moment // without a connection the paper stops where it was
        val goal = if (connected) 1f else 0f
        val heat = EngineMotion.heat(latest.effort ?: 0f)
        resting = !moves && turned == 0.0 && waking == goal && glow.heat == heat && latest == before && !waitedBefore && !waited
        if (resting) return
        seconds += dtSeconds
        waking = if (still) goal else waking + (goal - waking) * (1 - exp(-dtSeconds * if (connected) WAKES else FALLS_ASLEEP))
        if (abs(goal - waking) < .001f) waking = goal
        alive = EngineMotion.smooth(waking)
        glow.step(if (still) 10f else dtSeconds, heat)
        hot = glow.heat
        val rpm = latest.engine ?: 0f
        val runs = moves && !still
        turned = if (runs) dtSeconds * rpm / 60.0 / EngineMotion.SLOWED else 0.0
        crank += turned
        val shake = if (runs) rpm / 3500 * .35f + hot * .9f else 0f
        shakeX = sin(seconds * 97) * shake
        shakeY = cos(seconds * 83) * shake
        if (!still && (runs || !connected)) dots.step(dtSeconds, rpm, latest.egr ?: 0f, crank)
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
            if (animationsOff(context)) while (true) { state.advance(0f, SystemClock.elapsedRealtime(), still = true); delay(1_000) }
            // the moment a frame stands for, on the clock the recordings use: evenly spaced, unlike the moment it is worked out
            val offset = SystemClock.elapsedRealtimeNanos() - System.nanoTime()
            var last = withFrameNanos { it }
            while (true) {
                if (state.resting) delay(RESTING_MS)
                withFrameNanos { now ->
                    state.advance(((now - last) / 1e9f).coerceAtMost(.05f), (now + offset) / 1_000_000)
                    last = now
                }
            }
        }
    }
}

/** The user turned animations off in the phone's settings. */
internal fun animationsOff(context: Context) = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

@Composable
internal fun rememberEnginePainter(colors: PaperColors, fullRpm: Float): EnginePainter {
    val context = LocalContext.current
    val fontScale = LocalDensity.current.fontScale
    return remember(colors, fullRpm, fontScale) {
        fun face(id: Int) = checkNotNull(ResourcesCompat.getFont(context, id))
        EnginePainter(colors, face(R.font.barlow_medium), face(R.font.barlow_semibold), fontScale.coerceIn(1f, 1.25f), fullRpm)
    }
}

/** A past drive's engine with its speed line below: the 390 x 500 drawing, in the middle of the space there is. */
@Composable
internal fun EngineCanvas(state: EngineState, painter: EnginePainter, modifier: Modifier = Modifier) {
    Canvas(modifier.preferredFrameRate(FRAMES_PER_SECOND)) {
        val scale = min(size.width / EnginePainter.WIDTH, size.height / EnginePainter.HEIGHT)
        inDrawingUnits(state, painter, scale, top = 0f) { canvas ->
            painter.warm(state.hot)
            painter.engine(canvas, state.latest, state.crank, state.turned, state.shakeX, state.shakeY, state.cylinders, state.dots, state.hot)
            painter.pipeNames(canvas)
            painter.speedLine(canvas, state.latest, state.car.history, state.timeMs, state.car.flags(), state.hot)
        }
    }
}

/** The live car's engine alone, standing on the foot of the space there is. All its heat stays inside it (D64). */
@Composable
internal fun LiveEngine(state: EngineState, painter: EnginePainter, modifier: Modifier = Modifier) {
    Canvas(modifier.preferredFrameRate(FRAMES_PER_SECOND)) {
        val high = EnginePainter.ENGINE_BOTTOM - EnginePainter.ENGINE_TOP
        val scale = min(size.width / EnginePainter.WIDTH, size.height / high)
        inDrawingUnits(state, painter, scale, top = size.height - EnginePainter.ENGINE_BOTTOM * scale) { canvas ->
            painter.engine(canvas, state.latest, state.crank, state.turned, state.shakeX, state.shakeY, state.cylinders, state.dots, state.hot * LIVE_HEAT, gasHot = state.hot)
        }
    }
}

/**
 * Draws in the drawing's own units, [scale] pixels each, 390 wide in the middle of the space there is and from [top]
 * down, and tells the painter where the screen's margins and edge fall.
 */
private inline fun DrawScope.inDrawingUnits(state: EngineState, painter: EnginePainter, scale: Float, top: Float, draw: (android.graphics.Canvas) -> Unit) {
    state.frame // read here, so that a new frame draws again
    if (scale <= 0) return
    val shift = (size.width - EnginePainter.WIDTH * scale) / 2
    drawIntoCanvas {
        val canvas = it.nativeCanvas
        canvas.save()
        canvas.translate(shift, top)
        canvas.scale(scale, scale)
        painter.prepare(scale, marginAt = (MARGIN.toPx() - shift) / scale, penAt = (size.width - MARGIN.toPx() - shift) / scale, edgeAt = -shift / scale)
        draw(canvas)
        canvas.restore()
    }
}

internal const val FRAMES_PER_SECOND = 120f
private const val RESTING_MS = 100L
/** The live engine's metal glows a little less than a past drive's, as drawn in docs/design/app-lab-2026-12-22.html. */
private const val LIVE_HEAT = .75f
