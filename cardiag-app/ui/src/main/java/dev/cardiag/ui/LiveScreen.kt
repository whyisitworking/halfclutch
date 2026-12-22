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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.check.CheckSource
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Level
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.RecorderState
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.LiveEngine
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.ThinLine
import dev.cardiag.ui.engine.animationsOff
import dev.cardiag.ui.engine.rememberEnginePainter
import dev.cardiag.words.Hearing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * The live car (D64): the words, the engine with its thin line, and the row that opens into the bar, each in one place
 * whatever happens. Away from the car, and in one the app cannot read, other things stand in the engine's place.
 * Laid out as docs/design/app-lab-2026-12-22.html.
 */
@Composable
internal fun LiveScreen(
    car: LiveSource, hearing: Hearing, engine: EngineState, nowMs: () -> Long, live: LiveModel, home: StateFlow<Home?>, check: CheckSource, anyScans: Boolean, sheet: Sheet?,
    coach: StateFlow<CoachState>, habits: List<String>, reading: StateFlow<Boolean>, actions: ScreenActions,
) {
    val colors = paperColors()
    val sizes = rememberLiveSizes()
    val context = LocalContext.current
    val still = remember(context) { animationsOff(context) }
    val state by car.state.collectAsStateWithLifecycle()
    val coaching by coach.collectAsStateWithLifecycle()
    val atHome by home.collectAsStateWithLifecycle()
    val checked by check.check.collectAsStateWithLifecycle()
    val lastCheck by check.lastCheck.collectAsStateWithLifecycle()
    val facts = {
        LiveFacts(state, car.snapshot(), coaching, live.check(), live.ended, live.quietSinceMs, live.troubleSinceMs, atHome, nowMs(), engine.hot) { Formats.checkTime(it.atMs, System.currentTimeMillis()) }
    }
    val now = ticking(200, listOf(state, coaching, checked, atHome)) { facts().let { liveWords(it) to middle(it.recorder, it.car) } }
    val words by now.part { it.first }
    val middle by now.part { it.second }

    val rise = with(LocalDensity.current) { 12.dp.roundToPx() }
    RunEngine(engine)
    Box(Modifier.fillMaxSize().drawBehind { drawRect(colors.paper) }) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets(top = sizes.top.dp, bottom = sizes.foot.dp)))) {
            Column(Modifier.padding(horizontal = sizes.margin.dp)) {
                Caption(words.caption, state.demo, coaching.takeIf { it.on && middle == Middle.ENGINE && !state.demo }, sizes, colors, actions)
                val tap = words.tap
                Sentence(words, sizes, colors, still, if (tap == null) Modifier else Modifier.pressable(clickLabel = tap.label) {
                    when (tap) {
                        Tap.ALLOW -> actions.allowAdapter()
                        Tap.DRIVE_DONE -> actions.openSheet(Sheet.DriveDone)
                        Tap.SCAN -> actions.openScan()
                    }
                })
            }
            AnimatedContent(
                middle, Modifier.fillMaxWidth().weight(1f),
                transitionSpec = {
                    // the engine fades in by itself, in its place
                    val comes = if (targetState == Middle.ENGINE) EnterTransition.None else fadeIn(tween(BODY_MS, easing = COMES)) + slideInVertically(tween(BODY_MS, easing = COMES)) { rise }
                    comes togetherWith fadeOut(tween(BODY_GOES_MS))
                },
                label = "middle",
            ) { shown ->
                when (shown) {
                    Middle.ENGINE -> Engine(engine, state.paused, words, sizes, colors, still)
                    Middle.HOME -> HomeBody(atHome, lastCheck, state.link, sizes, colors, actions, Modifier.fillMaxSize())
                    Middle.NEW_CAR -> NewCarBody(sizes, colors, Modifier.fillMaxSize())
                }
            }
            val row = Modifier.padding(horizontal = sizes.margin.dp)
            // an example is only watched: its row keeps its room, empty
            if (state.demo && !state.recording) Spacer(row.height(Pen.ROW.dp)) else Foot(state, hearing, engine, nowMs, live, can(state, middle, anyScans), sizes, colors, still, actions, row)
        }
    }
    if (sheet == Sheet.Coach) CoachSheet(coaching, habits, actions) { actions.closeSheet(Sheet.Coach) }
    DriveDoneSheet(sheet == Sheet.DriveDone, words.tap == Tap.DRIVE_DONE, coaching.review, coaching.summary, SUMMARY_FOOT, reading, actions)
}

@Composable
internal fun rememberLiveSizes(): LiveSizes {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    return remember(density, window) { LiveSizes(window.height / density.density, density.fontScale) }
}

/** What the sentence is about; the way back from an example; and at the right, while the [coach] is on, its voice to mute. */
@Composable
private fun Caption(caption: String, example: Boolean, coach: CoachState?, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions) {
    Row(Modifier.fillMaxWidth().height(sizes.caption.dp), verticalAlignment = Alignment.CenterVertically) {
        if (example) CaptionIcon(R.drawable.ic_back, "End the example", colors, Modifier.absoluteOffset(x = (-12).dp), actions::back)
        Words(caption, Type.liveCaption.sized(sizes.captionText.dp), Modifier.weight(1f), maxLines = 1) { colors.soft }
        if (coach != null) {
            val muted = coach.level == Level.SILENT
            CaptionIcon(if (muted) R.drawable.ic_coach_muted else R.drawable.ic_coach, if (muted) "Unmute the coach" else "Mute the coach", colors, Modifier.absoluteOffset(x = 12.dp)) { actions.muteCoach(!muted) }
        }
    }
}

@Composable
private fun CaptionIcon(icon: Int, label: String, colors: PaperColors, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.size(48.dp).pressable(onClick = onClick), contentAlignment = Alignment.Center) { Image(painterResource(icon), label, colorFilter = ColorFilter.tint(colors.ink)) }

/** The engine over its line, where [LiveSizes.place] puts them. It fades in with the connection, dims for a moment as [words] arrive, and stands still and faded while the cable is out. */
@Composable
private fun Engine(engine: EngineState, paused: Boolean, words: LiveWords, sizes: LiveSizes, colors: PaperColors, still: Boolean) {
    val dim = remember { Animatable(0f) }
    val arrives = arrivesNow(words, still)
    LaunchedEffect(words.sentence, words.key) {
        if (arrives) {
            dim.animateTo(1f, tween(DIM_MS, easing = EASE))
            delay(DIMMED_MS)
        }
        dim.animateTo(0f, tween(DIM_MS, easing = EASE))
    }
    Layout({
        LiveEngine(
            engine, rememberEnginePainter(colors, engine.car.redLineRpm),
            Modifier.graphicsLayer {
                clip = true
                val faded = if (paused) DIMMED + (1 - DIMMED) * engine.alive else engine.alive
                alpha = minOf(faded, 1 - (1 - DIMMED) * dim.value)
            }.semantics { role = Role.Image; contentDescription = "The engine, moving with the real one" },
        )
        ThinLine(
            engine, colors, sizes.margin.dp,
            Modifier.semantics { role = Role.Image; contentDescription = "Engine speed over the last few seconds" },
        )
    }) { (drawing, line), room ->
        val at = sizes.place(room.maxWidth.toDp().value, room.maxHeight.toDp().value)
        val drawn = drawing.measure(Constraints.fixed(room.maxWidth, at.engine.dp.roundToPx()))
        val under = line.measure(Constraints.fixed(room.maxWidth, at.line.dp.roundToPx()))
        layout(room.maxWidth, room.maxHeight) {
            drawn.place(0, at.above.dp.roundToPx())
            under.place(0, (at.above + at.engine + at.gap).dp.roundToPx())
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
    val showing = remember { LiveModel.Showing() }
    // said only once it is really on storage
    val mark: State<MarkWords> = ticking(200, kept to state.paused) { markWords(state.paused, hearing.listening, live.notice(kept, showing)) }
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
