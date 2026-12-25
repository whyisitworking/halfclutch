package dev.cardiag.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Remark
import dev.cardiag.coach.Retelling
import dev.cardiag.recording.DrivePlayer
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.PastDrive
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.engine.WholeLine
import dev.cardiag.ui.engine.animationsOff
import dev.cardiag.words.Hearing

/** A past drive being looked at: its [player], the engine that shows it, and the coach's words told again as it plays. On the screen's thread only. */
class Replay(val player: DrivePlayer, private val retelling: Retelling? = null) {
    internal val engine = EngineState(player, momentAt = ::moment, isWaiting = player::waiting)

    /** What may be said aloud as the drive plays; none while the coach is off. */
    internal var aloud: List<Remark> = emptyList()

    /** Where playing began, or was moved to last: what the coach said before it is not shown. */
    internal var fromMs = 0L

    /** The line is under a finger. */
    internal var held by mutableStateOf(false)
        private set

    /** The moment whose time was pressed on the drive's page: what the coach says of it is told whatever is being worked on. */
    internal var asked by mutableStateOf<Long?>(null)
        private set

    /** It stood still to be spoken about, and plays on once the words are done. */
    private var goesOn = false

    private fun moment(frameMs: Long): Long {
        val at = player.advance(frameMs)
        if (at < fromMs) fromMs = at // played again from the start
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
        engine.advance(0f, SystemClock.elapsedRealtime())
    }

    /** Goes on from the moment shown, playing if it did. */
    internal fun letGo() {
        held = false
        player.letGo()
    }

    /** From just before [moment], or from the start. */
    fun playFrom(moment: Long?) {
        asked = moment
        show(((moment ?: 0) - LEAD_MS).coerceAtLeast(0))
        play()
    }

    /** Plays on from where it is. */
    internal fun play() {
        goesOn = false
        letGo()
        player.play()
    }

    /** Stands still while the driver speaks about it, until [wordsDone]. */
    fun standStill() {
        val on = goesOn || player.playing.value
        rest()
        goesOn = on
    }

    /** Plays on if it stood still for the words, and nothing else has stopped or started it since. */
    fun wordsDone() { if (goesOn) play() }

    /** The drive stands still, and whoever speaks is cut. */
    fun rest() {
        goesOn = false
        player.pause()
        retelling?.stop()
    }

    fun close() {
        rest()
        player.close()
    }
}

/**
 * A past drive, played (D66): the live screen with the same words, engine, line and bar in the same places. Only two
 * things differ, because the drive is over: Stop is Pause, and the line shows the whole drive and can be dragged. The
 * coach's words are told again where it would have said them, unless the car plugged in now [car] is itself moving.
 */
@Composable
internal fun ReplayScreen(replay: Replay, past: PastDrive, coach: CoachState, car: LiveSource, hearing: Hearing, nowMs: () -> Long, actions: ScreenActions) {
    val colors = paperColors()
    val sizes = rememberLiveSizes()
    val context = LocalContext.current
    val still = remember(context) { animationsOff(context) }
    val player = replay.player
    val live by car.state.collectAsStateWithLifecycle()
    val playing by player.playing.collectAsStateWithLifecycle()
    val marks by player.marks.collectAsStateWithLifecycle()
    val notes by player.notes.collectAsStateWithLifecycle()
    val today = today()

    val said = remember(past.said, coach.focus, replay.asked) { past.said?.filter { coach.speaksOf(it.reason) || it.momentMs == replay.asked } }
    val shown = if (coach.on) said.orEmpty() else emptyList()
    val moving by ticking(500, live) { live.connected && (car.snapshot().speed ?: 0f) >= MOVING_KMH }
    // nor into the microphone
    SideEffect { replay.aloud = if (moving || hearing.listening) emptyList() else shown }
    // turned on, the coach begins here, not with what it said before
    val was = remember(replay) { booleanArrayOf(coach.on) }
    LaunchedEffect(coach.on) { if (was[0] != coach.on) { was[0] = coach.on; replay.fromMs = player.positionMs } }

    val wide = LocalWindowInfo.current.containerSize.width / LocalDensity.current.density - 2 * sizes.margin
    val dpMs = player.lengthMs / wide
    val title = remember(player, today) { shortTitle(player.drive, today) }
    val now = ticking(200, listOf(coach.on, said, replay.held, live)) {
        val caption = listOfNotNull(recordingElsewhere(live, nowMs()), title).joinToString(" · ")
        replayWords(caption, coach.on, said, player.positionMs, replay.fromMs, replay.held, (NEAR_DP * dpMs).toLong(), player.snapshot(), replay.engine.hot, player.waiting)
    }
    val dragged by remember(replay, said, coach.on, dpMs) {
        // under the finger the words follow it, not the clock
        derivedStateOf { if (replay.held && coach.on) nearest(said.orEmpty(), replay.engine.momentMs, (NEAR_DP * dpMs).toLong())?.text else null }
    }
    val words = now.value.let { w -> dragged?.let { LiveWords(w.caption, it, announced = false) } ?: w }

    val overEngine = remember { OverEngine() }
    RunEngine(replay.engine)
    Paper(sizes, colors) {
        Column {
            Column(Modifier.padding(horizontal = sizes.margin.dp)) {
                CaptionRow(words.caption, coach.on, sizes, colors, actions, "Back to the drive’s page")
                Sentence(words, sizes, colors, still, overEngine.sentence, low = true)
            }
            EngineOver(replay.engine, paused = false, words, sizes, colors, still, Modifier.fillMaxWidth().weight(1f).then(overEngine.room(sizes))) {
                WholeLine(replay, playing, past.shape, shown, marks, (LANDS_DP * dpMs).toLong(), sizes.margin.dp, colors)
            }
            val notices = remember(replay) { Notices(nowMs) }
            val kept = Kept(notes.marks, notes.words, notes.wordsLost, hearing, notes.marksLost)
            val mark = ticking(200, kept) { markWords(paused = false, hearing.listening, notices.of(kept)) }
            val time = ticking(200, replay) { player.positionMs / 1000 * 1000 }
            PastBar(playing, mark, time, { if (playing) replay.rest() else replay.play() }, colors, actions, Modifier.padding(horizontal = sizes.margin.dp))
        }
    }
}

/** How near a remark's moment, in dp along the line, its words are shown under the finger, and the finger lands on it. */
private const val NEAR_DP = 4f
private const val LANDS_DP = 7f
private const val MOVING_KMH = 3f
