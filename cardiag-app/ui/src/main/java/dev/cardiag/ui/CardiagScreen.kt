package dev.cardiag.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import dev.cardiag.check.CheckSource
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.LessonBook
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.PastDrive
import dev.cardiag.recording.PastScan
import dev.cardiag.recording.ScanPress
import dev.cardiag.recording.ScanSource
import dev.cardiag.scan.ScanInfo
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.animationsOff
import dev.cardiag.words.Hearing
import kotlinx.coroutines.flow.StateFlow

/** What the user can ask for. */
interface ScreenActions {
    fun record()
    /** Marks this moment; while the driver is being listened to, says that they are done. */
    fun mark()
    /** Android's question whether the app may use the adapter. */
    fun allowAdapter()
    /** Mark what was felt when the finger came down, [heldMs] ago, and listen to what the driver says about it. */
    fun markAndListen(heldMs: Long)
    /** Also ends a drive whose cable came out. */
    fun stopRecording()
    fun share(drive: DriveInfo)
    /** The same file as [share], into the phone's Downloads folder. */
    fun download(drive: DriveInfo)
    /** History, one step deeper than the car. */
    fun openDrives()
    /** The page of a past drive, from History. */
    fun open(drive: DriveInfo)
    /** The page of the drive [id] just saved, from the car. */
    fun openSaved(id: String)
    /** Plays the drive whose page is shown, from just before [moment], or from the start. */
    fun play(moment: Long? = null)
    /** One step back: from a drive played to its page, from there to History or the car, from a lesson to where it was opened, from an example to its lesson. */
    fun back()
    /** The list of scans, one step deeper than the car (D54). Opening it sends nothing. */
    fun openScan()
    /** One scan session from the list (D54). Opening it sends nothing. */
    fun openScanSession(scan: String?)
    /** New scan session: asks for a new scan, which starts once the car allows (D49, D54), and shows it. */
    fun newScanSession()
    /** Play on the stopped scan [scan], or with [longSweep] its long sweep: asks for it, as [newScanSession] does. */
    fun askScan(scan: String?, longSweep: Boolean)
    /** The two answers of a car the app does not know, which start the scan asked for. */
    fun answerScan(parked: Boolean, engineRunning: Boolean)
    fun pauseScan()
    fun shareScan(scan: ScanInfo)
    /** How the coach goes along (D76), on this drive, the next and every past one played (D66). */
    fun coach(mode: CoachMode)
    /** Whether a drive records itself once the car moves off (D71). */
    fun autoRecord(on: Boolean)
    /** How it coaches and what it talks about, one step deeper than the car (D76). */
    fun openCoach()
    /** A lesson, from the coach's page or from a drive's. */
    fun openLesson(id: String)
    /** Whether the coach talks about [lesson]'s things from now on. */
    fun talkAbout(lesson: String, on: Boolean)
    /** Whether the coach also says why a mistake matters (D80). */
    fun tellWhy(on: Boolean)
    /** Reads [text] aloud, while parked. */
    fun listen(text: String)
    fun stopListening()
    /** Plays a lesson's example clip, an asset, as if it were the car. */
    fun playExample(asset: String)
}

/**
 * The whole app: the live car; one step deeper History, the scans or the coach; and deeper still, a past drive's page,
 * that drive played, or a lesson. [reading] is true while a lesson is read aloud. The live screen tells the engine
 * [check].
 */
@Composable
fun CardiagScreen(
    car: LiveSource, scanning: ScanSource, asked: StateFlow<ScanPress.Wish?>, hearing: Hearing, engine: EngineState, nowMs: () -> Long, live: LiveModel, check: CheckSource,
    drives: List<PastDrive>, scans: List<PastScan>, sharing: Sharing, place: Place<Replay>, coach: StateFlow<CoachState>,
    lessons: LessonBook, reading: StateFlow<Boolean>, actions: ScreenActions,
) {
    val state by car.state.collectAsStateWithLifecycle()
    val playing = (place as? Place.Playing)?.drive?.player?.playing?.collectAsStateWithLifecycle()?.value ?: false
    // so that Back leads to the same place in the list
    val kept = rememberSaveableStateHolder()
    val colors = paperColors()
    // forward, or on the way back
    val side = remember { intArrayOf(1) }
    val context = LocalContext.current
    val crossing = rememberCrossing(remember(context) { animationsOff(context) })
    val scope = rememberCoroutineScope()
    val pages = remember { SeekablePages(place) }
    val turn = remember { Turn(pages, scope) }
    SideEffect { turn.crossing = crossing; turn.still = crossing.still }
    LaunchedEffect(place) { turn.to(place) }
    // one step back at a time; a lesson's example plays at the car, and Back ends it and returns to the lesson
    PredictiveBackHandler(enabled = place != Place.Live || state.demo) { turn.follow(it, place.behind(), actions::back) }
    CompositionLocalProvider(LocalCrossing provides crossing) { rememberTransition(pages.state, "screen").AnimatedContent(
        // the paper between two screens
        Modifier.drawBehind { drawRect(colors.paper) }.then(crossing.modifier).then(if (state.keepsAwake || playing) Modifier.keepScreenOn() else Modifier),
        transitionSpec = {
            side[0] = if (targetState.depth < initialState.depth) -1 else 1
            fadeIn(tween(ENTERS_MS, LEAVES_MS, ENTERS)) togetherWith fadeOut(tween(LEAVES_MS, easing = LinearEasing)) using null
        },
        // another scan or another drive is the same screen; every other place is one of its own
        contentKey = { it::class },
    ) { shown -> Drifting({ side[0] }) { Box(if (shown::class == place::class) Modifier else Modifier.deaf(), propagateMinConstraints = true) {
        when (shown) {
            Place.Live -> LiveScreen(car, hearing, engine, nowMs, live, check, scans.isNotEmpty(), coach, lessons, actions)
            Place.Drives -> kept.SaveableStateProvider("drives") { DrivesScreen(drives, state.auto, actions) }
            Place.Scan -> kept.SaveableStateProvider("scans") { ScansScreen(scanning, state, scans, actions) }
            is Place.Session -> ScanScreen(shown, scanning, asked, state, scans, sharing, actions)
            Place.Coach -> kept.SaveableStateProvider("coach") { CoachScreen(lessons, coach.collectAsStateWithLifecycle().value, actions) }
            is Place.Lesson -> lessons.lesson(shown.id)?.let {
                LessonScreen(it, coach.collectAsStateWithLifecycle().value.focus.contains(it.id), shown.from?.drive?.player?.drive, drives, state, reading, actions)
            }
            is Place.Drive -> kept.SaveableStateProvider(shown.drive.player.drive.id) { DriveScreen(past(shown.drive, drives), shown.fromCar, lessons, sharing, actions) }
            is Place.Playing -> ReplayScreen(shown.drive, engine.view, past(shown.drive, drives), coach.collectAsStateWithLifecycle().value, lessons, car, nowMs, actions)
        }
    } } } }
}

/** Takes no presses: a screen that is leaving, or one that is only seen behind the one a finger is swiping away. */
private fun Modifier.deaf() = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/** What is known of the drive looked at; the list may not have it yet, just after it was saved. */
private fun past(replay: Replay, drives: List<PastDrive>): PastDrive =
    replay.player.drive.let { d -> drives.firstOrNull { it.info.id == d.id } ?: PastDrive(d, null, null, emptyList()) }

/** How things move into place: quickly, then gently, as on the reference page. */
internal fun <T> settle() = tween<T>(280, easing = ENTERS)
