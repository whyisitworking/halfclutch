package dev.cardiag.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.check.CheckSource
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.LessonBook
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.RecorderState
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.CarViewChoice
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.SeeThroughCar
import dev.cardiag.ui.engine.ThinLine
import dev.cardiag.ui.engine.ViewName
import dev.cardiag.ui.engine.animationsOff
import dev.cardiag.words.Hearing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * The live car (D64): its two switches, the words, the see-through car with its thin line, and the row that opens into the bar,
 * each in one place whatever happens. Away from the car, and in one the app cannot read, other things stand in the
 * engine's place. Laid out as docs/design/balance-and-context-2026-12-26.html (D71).
 */
@Composable
internal fun LiveScreen(
    car: LiveSource, hearing: Hearing, engine: EngineState, nowMs: () -> Long, live: LiveModel, check: CheckSource, anyScans: Boolean,
    coach: StateFlow<CoachState>, lessons: LessonBook, actions: ScreenActions,
) {
    val colors = paperColors()
    val sizes = rememberLiveSizes()
    val context = LocalContext.current
    val still = remember(context) { animationsOff(context) }
    val state by car.state.collectAsStateWithLifecycle()
    val coaching by coach.collectAsStateWithLifecycle()
    val checked by check.check.collectAsStateWithLifecycle()
    val facts = {
        LiveFacts(
            state, car.snapshot(), coaching, working(coaching, lessons), live.check(), live.ended, live.quietSinceMs, live.troubleSinceMs, nowMs(), engine.hot,
            live.coachSetMs, live.autoSetMs, live.untold,
        ) { Formats.checkTime(it.atMs, System.currentTimeMillis()) }
    }
    val now = ticking(200, listOf(state, coaching, checked)) { facts().let { liveWords(it) to middle(it.recorder, it.car) } }
    val words by now.part { it.first }
    val middle by now.part { it.second }

    val rise = with(LocalDensity.current) { 12.dp.roundToPx() }
    RunEngine(engine)
    Paper(sizes, colors) {
        // an example is only watched; a drive being recorded has nothing left to record by itself
        TopBar(
            sizes, colors, actions, if (state.demo) Back("Lesson", "End the example") else null,
            auto = state.auto.takeIf { !state.demo && !state.recording && middle != Middle.NEW_CAR }, coach = coaching.mode.takeIf { !state.demo && middle != Middle.NEW_CAR },
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AnimatedContent(
                middle, Modifier.fillMaxSize().drift(),
                transitionSpec = {
                    // the engine fades in by itself, in its place
                    val comes = if (targetState == Middle.ENGINE) EnterTransition.None else fadeIn(tween(BODY_MS, easing = COMES)) + slideInVertically(tween(BODY_MS, easing = COMES)) { rise }
                    comes togetherWith fadeOut(tween(BODY_GOES_MS))
                },
                label = "middle",
            ) { shown ->
                when (shown) {
                    Middle.ENGINE -> CarOver(engine, engine.view, state.paused, words, sizes, colors, still) {
                        ThinLine(engine, { if (state.demo) emptyList() else live.dots() }, still, colors, LiveSizes.MARGIN.dp, Modifier.semantics { role = Role.Image; contentDescription = "Engine speed over the last minute" })
                    }
                    Middle.HOME -> HomeBody(state.link, sizes, colors, Modifier.fillMaxSize())
                    Middle.NEW_CAR -> NewCarBody(sizes, colors, Modifier.fillMaxSize())
                }
            }
            val tap = words.tap
            Sentence(words, sizes, colors, still, Modifier.padding(horizontal = LiveSizes.MARGIN.dp).offset(y = sizes.wordsAt.dp).drift(8f).then(if (tap == null) Modifier else Modifier.pressable(clickLabel = tap.label) {
                when (tap) {
                    Tap.ALLOW -> actions.allowAdapter()
                    Tap.DRIVE_DONE -> live.ended?.drive?.let(actions::openSaved)
                    Tap.SCAN -> actions.openScan()
                }
            }))
        }
        val row = Modifier.padding(horizontal = LiveSizes.MARGIN.dp)
        // an example's row keeps its room, empty
        if (state.demo && !state.recording) Spacer(row.height(LiveSizes.ROW.dp)) else Foot(state, hearing, engine, nowMs, live, can(state, middle, anyScans), sizes, colors, still, actions, row)
    }
}

@Composable
internal fun rememberLiveSizes(): LiveSizes {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val insets = WindowInsets.safeDrawing
    val top = insets.getTop(density)
    val bottom = insets.getBottom(density)
    return remember(density, window, top, bottom) {
        fun dp(px: Int) = px / density.density
        LiveSizes(dp(window.height), density.fontScale, dp(window.width), dp(top), dp(bottom))
    }
}

/** The see-through car over its view's name and its [line], live or past, where [LiveSizes] puts them below the top bar. It fades in with the connection, dims for a moment as [words] arrive, and stands still and faded while the cable is out. */
@Composable
internal fun CarOver(engine: EngineState, view: CarViewChoice, paused: Boolean, words: LiveWords, sizes: LiveSizes, colors: PaperColors, still: Boolean, modifier: Modifier = Modifier, line: @Composable () -> Unit) {
    val dim = remember { Animatable(0f) }
    val arrives = arrivesNow(words, still)
    LaunchedEffect(words.title, words.key) {
        if (arrives) {
            dim.animateTo(1f, tween(DIM_MS, easing = EASE))
            delay(DIMMED_MS)
        }
        dim.animateTo(0f, tween(DIM_MS, easing = EASE))
    }
    fun there() = if (paused) DIMMED + (1 - DIMMED) * engine.alive else engine.alive
    Layout({
        SeeThroughCar(engine, view, colors, still, Modifier.graphicsLayer { clip = true; alpha = minOf(there(), 1 - (1 - DIMMED) * dim.value) })
        ViewName(view, sizes, colors, Modifier.graphicsLayer { alpha = there() }.padding(horizontal = LiveSizes.MARGIN.dp))
        line()
    }, modifier) { (drawing, name, below), room ->
        fun Measurable.at(high: Float) = measure(Constraints.fixed(room.maxWidth, high.dp.roundToPx()))
        val drawn = drawing.at(sizes.car)
        val named = name.at(sizes.nameHigh)
        val under = below.at(sizes.line)
        fun Float.fromBar() = (this - LiveSizes.BAR_ROOM).dp.roundToPx()
        layout(room.maxWidth, room.maxHeight) {
            if (sizes.car > 0) {
                drawn.place(0, sizes.carTop.fromBar())
                named.place(0, sizes.nameAt.fromBar())
            }
            under.place(0, sizes.lineAt.fromBar())
        }
    }
}

/** The row and its bar, with the words that change while recording. */
@Composable
private fun Foot(
    state: RecorderState, hearing: Hearing, engine: EngineState, nowMs: () -> Long, live: LiveModel, can: Can,
    sizes: LiveSizes, colors: PaperColors, still: Boolean, actions: ScreenActions, modifier: Modifier,
) {
    val kept = Kept(state.marks, state.words, state.wordsLost, hearing)
    val notices = remember { Notices(nowMs) }
    // said only once it is really on storage
    val mark: State<MarkWords> = ticking(200, kept to state.paused) { markWords(state.paused, hearing.listening, notices.of(kept)) }
    val time = ticking(200, state) { recordedMs(state, live.pausedAtMs, nowMs()) / 1000 * 1000 }
    RecordRow(state, can, mark, time, { (engine.momentMs - state.sinceMs) / 1000f }, sizes, colors, still, actions, modifier)
}

private const val BODY_MS = 300
private const val BODY_GOES_MS = 90
/** How much of the engine can be seen while words arrive or the cable is out. */
private const val DIMMED = .42f
private const val DIM_MS = 400
private const val DIMMED_MS = 2_200L
private val EASE = CubicBezierEasing(.25f, .1f, .25f, 1f)
