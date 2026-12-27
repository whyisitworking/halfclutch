package dev.cardiag.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Remark
import dev.cardiag.coach.Retelling
import dev.cardiag.recording.DrivePlayer
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.PastDrive
import dev.cardiag.ui.engine.CarViewChoice
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.WholeLine
import dev.cardiag.ui.engine.animationsOff
import kotlinx.coroutines.delay

/** A past drive being looked at: its [player], the engine that shows it, and the coach's words told again as it plays. On the screen's thread only. */
class Replay(val player: DrivePlayer, private val retelling: Retelling? = null) {
    internal val engine = EngineState(player, momentAt = ::moment, isWaiting = player::waiting)

    /** What may be said aloud as the drive plays; none while the coach is passive. */
    internal var aloud: List<Remark> = emptyList()

    /** Where playing began, or was moved to last: what the coach said before it is not shown. */
    internal var fromMs = 0L

    /** The last press of the coach's button since then. */
    internal var pressed by mutableStateOf<Pressed?>(null)

    /** The line is under a finger. */
    internal var held by mutableStateOf(false)
        private set

    /** The moment whose time was pressed on the drive's page: what the coach says of it is told whatever is being worked on. */
    internal var asked by mutableStateOf<Long?>(null)
        private set

    /** The moment gone to by hand, by its time or with an arrow: what is said of it is named before it comes. */
    internal var coming by mutableStateOf<Long?>(null)
        private set

    private fun moment(frameMs: Long): Long {
        val at = player.advance(frameMs)
        if (at < fromMs) { fromMs = at; pressed = null } // played again from the start
        // the drive is over, but what is being said may be finished
        val over = at == player.lengthMs && !player.playing.value && !held && aloud.isNotEmpty()
        if (!over) retelling?.follow(at, player.moves && !player.waiting, aloud)
        return at
    }

    /** Shows another moment at once, even where the screen is drawn only once a second, and stays on it until [letGo]. */
    internal fun show(atMs: Long) {
        held = true
        player.hold(atMs)
        fromMs = player.positionMs
        pressed = null
        engine.advance(0f, SystemClock.elapsedRealtime(), placed = true)
    }

    /** Goes on from the moment shown, playing if it did. */
    internal fun letGo() {
        held = false
        player.letGo()
    }

    /** From just before [moment], or from the start. */
    fun playFrom(moment: Long?) {
        asked = moment
        coming = moment
        show(((moment ?: 0) - LEAD_MS).coerceAtLeast(0))
        play()
    }

    /** Goes on from [atMs], just before the moment [coming] if a comment is there, playing if it did. */
    internal fun goTo(atMs: Long, coming: Long?) {
        this.coming = coming
        show(atMs)
        letGo()
    }

    /** Plays on from where it is. */
    internal fun play() {
        letGo()
        player.play()
    }

    /** The drive stands still, and whoever speaks is cut. */
    fun rest() {
        player.pause()
        retelling?.stop()
    }

    fun close() {
        rest()
        player.close()
    }
}

/**
 * A past drive, played (D66): the live screen with the same words, car, line and bar in the same places. Only two
 * things differ, because the drive is over: the bar pauses it and goes from comment to comment instead of marking
 * moments (D73), and the line shows the whole drive and can be dragged. The
 * coach's words are told again where it would have said them, unless the car plugged in now [car] is itself moving.
 */
@Composable
internal fun ReplayScreen(replay: Replay, view: CarViewChoice, past: PastDrive, coach: CoachState, lessons: LessonBook, car: LiveSource, nowMs: () -> Long, actions: ScreenActions) {
    val colors = paperColors()
    val sizes = rememberLiveSizes()
    val context = LocalContext.current
    val still = remember(context) { animationsOff(context) }
    val player = replay.player
    val live by car.state.collectAsStateWithLifecycle()
    val playing by player.playing.collectAsStateWithLifecycle()
    val marks by player.marks.collectAsStateWithLifecycle()
    val today = today()

    val said = remember(past.said, coach.mode, coach.focus, coach.whys, replay.asked) { told(past, coach, replay.asked) }
    val shown = said.orEmpty()
    // what the finger and the arrows find: what was told beforehand is nobody's moment
    val found = remember(said) { shown.filter { !it.reason.aside } }
    val moving by ticking(500, live) { live.connected && (car.snapshot().speed ?: 0f) >= MOVING_KMH }
    SideEffect { replay.aloud = if (moving || !coach.talks) emptyList() else shown }
    // what a press of the coach's button did is told for a while, where it was pressed
    val was = remember(replay) { arrayOf(coach.mode) }
    LaunchedEffect(coach.mode) {
        if (was[0] == coach.mode) return@LaunchedEffect
        was[0] = coach.mode
        val told = Pressed(coachIs(coach, nowMs()), player.positionMs)
        replay.pressed = told
        delay(SHOWN_MS)
        if (replay.pressed == told) replay.pressed = told.copy(over = true)
    }

    val wide = LocalWindowInfo.current.containerSize.width / LocalDensity.current.density - 2 * LiveSizes.MARGIN
    val dpMs = player.lengthMs / wide
    val title = remember(player, today) { shortTitle(player.drive, today) }
    val nearMs = (NEAR_DP * dpMs).toLong()
    val works = working(coach, lessons, past = true)
    val now = ticking(200, listOf(coach, said, replay.held, replay.coming, replay.pressed)) {
        replayWords(works, coach.mode, said, replay.coming, player.positionMs, replay.fromMs, replay.held, nearMs, player.snapshot(), replay.engine.hot, player.waiting, replay.pressed)
    }
    val dragged by remember(replay, said, nearMs) {
        // under the finger the words follow it, not the clock
        derivedStateOf { if (replay.held) nearest(said.orEmpty(), replay.engine.momentMs, nearMs) else null }
    }
    val words = dragged?.let { remarked(it) } ?: now.value
    val elsewhere by ticking(500, live) { recordingElsewhere(live, nowMs()) }

    RunEngine(replay.engine)
    Paper(sizes, colors) {
        TopBar(sizes, colors, actions, Back(listOfNotNull(elsewhere, title).joinToString(" · "), "Back to the drive’s page", nameKey(player.drive)), coach = coach.mode)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            CarOver(replay.engine, view, paused = false, words, sizes, colors, still, Modifier.fillMaxSize().drift()) {
                WholeLine(replay, playing, past.shape, found, past.dots, marks, (LANDS_DP * dpMs).toLong(), LiveSizes.MARGIN.dp, colors)
            }
            Sentence(words, sizes, colors, still, Modifier.padding(horizontal = LiveSizes.MARGIN.dp).offset(y = sizes.wordsAt.dp).drift(8f))
        }
        val stops = remember(found) { found.map(::before).sorted() }
        val time = ticking(200, replay) { player.positionMs / 1000 * 1000 }
        val steps = ticking(200, listOf(stops, replay.coming)) { Steps(stepWords(stops, player.positionMs), step(stops, player.positionMs, false, player.lengthMs) != null, step(stops, player.positionMs, true, player.lengthMs) != null) }
        PastBar(
            playing, stops.size, player.lengthMs, steps, time, { if (playing) replay.rest() else replay.play() },
            { forward -> step(stops, player.positionMs, forward, player.lengthMs)?.let { to -> replay.goTo(to, found.firstOrNull { before(it) == to }?.momentMs) } },
            colors, Modifier.padding(horizontal = LiveSizes.MARGIN.dp),
        )
    }
}

/** How near a remark's moment, in dp along the line, its words are shown under the finger, and the finger lands on it. */
private const val NEAR_DP = 4f
private const val LANDS_DP = 7f
private const val MOVING_KMH = 3f
