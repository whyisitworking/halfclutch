package dev.cardiag.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.check.CheckSource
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
    /** The coach's one switch, for this drive, the next and every past one played (D66). */
    fun coach(on: Boolean)
    /** What to work on, one step deeper than the car (D66). */
    fun openPractice()
    /** A lesson, from Practice or from a drive's page. */
    fun openLesson(id: String)
    /** What the coach speaks about from now on: one lesson's things, or everything. Shows Practice. */
    fun workOn(lesson: String?)
    /** Reads [text] aloud, while parked. */
    fun listen(text: String)
    fun stopListening()
    /** Plays a lesson's example clip, an asset, as if it were the car. */
    fun playExample(asset: String)
}

/**
 * The whole app: the live car; one step deeper History, the scans or Practice; and deeper still, a past drive's page,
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
    AnimatedContent(
        place,
        if (state.keepsAwake || playing) Modifier.keepScreenOn() else Modifier,
        transitionSpec = {
            val side = if (targetState.depth < initialState.depth) -1 else 1
            (slideInHorizontally(settle()) { it / 6 * side } + fadeIn(settle())) togetherWith (slideOutHorizontally(settle()) { -it / 6 * side } + fadeOut(settle()))
        },
        // another scan or another drive is the same screen; every other place is one of its own
        contentKey = { it::class },
        label = "screen",
    ) { shown ->
        when (shown) {
            Place.Live -> LiveScreen(car, hearing, engine, nowMs, live, check, scans.isNotEmpty(), coach, lessons, actions)
            Place.Drives -> kept.SaveableStateProvider("drives") { DrivesScreen(drives, actions) }
            Place.Scan -> kept.SaveableStateProvider("scans") { ScansScreen(scanning, state, scans, actions) }
            is Place.Session -> ScanScreen(shown, scanning, asked, state, scans, sharing, actions)
            Place.Practice -> kept.SaveableStateProvider("practice") { PracticeScreen(lessons, coach.collectAsStateWithLifecycle().value, actions) }
            is Place.Lesson -> lessons.lesson(shown.id)?.let {
                LessonScreen(it, coach.collectAsStateWithLifecycle().value.focus == it.id, shown.from != null, drives, state, reading, actions)
            }
            is Place.Drive -> kept.SaveableStateProvider(shown.drive.player.drive.id) { DriveScreen(past(shown.drive, drives), shown.fromCar, sharing, actions) }
            is Place.Playing -> ReplayScreen(shown.drive, past(shown.drive, drives), coach.collectAsStateWithLifecycle().value, car, hearing, nowMs, actions)
        }
    }
}

/** What is known of the drive looked at; the list may not have it yet, just after it was saved. */
private fun past(replay: Replay, drives: List<PastDrive>): PastDrive =
    replay.player.drive.let { d -> drives.firstOrNull { it.info.id == d.id } ?: PastDrive(d, null, null, emptyList()) }

/** How things move into place: quickly, then gently, as on the reference page. */
internal fun <T> settle() = tween<T>(280, easing = CubicBezierEasing(.16f, 1f, .3f, 1f))
