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
import dev.cardiag.coach.Level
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
    /** The list of past drives, one step deeper than the car. */
    fun openDrives()
    /** Play a past drive, from the list or, the last one, from the car. */
    fun open(drive: DriveInfo)
    /** One step back: from a drive to the list or the car, from a lesson to the lessons, from the list, the scan or the lessons to the car, from an example to its lesson. */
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
    /** The coach's switch and how often it may speak; kept between drives. */
    fun coach(on: Boolean, level: Level)
    /** Silences the coach's voice, or lets it speak as often as it did before. */
    fun muteCoach(mute: Boolean)
    /** The lessons, one step deeper than the car (D48). */
    fun openLessons()
    /** A lesson, one step deeper than the lessons. */
    fun openLesson(id: String)
    /** Reads [text] aloud, while parked. */
    fun listen(text: String)
    fun stopListening()
    /** Chooses the lesson for the next drive, and goes back to the car. */
    fun practise(id: String)
    /** Plays a lesson's example clip, an asset, as if it were the car. */
    fun playExample(asset: String)
    /** Lets go of the lesson chosen or being practised. */
    fun stopLesson()
    /** Raises [sheet] over the place shown. */
    fun openSheet(sheet: Sheet)
    /** Lowers [sheet], if it is the one raised. */
    fun closeSheet(sheet: Sheet)
}

/**
 * The whole app: the live car; one step deeper the list of past drives, the scan or the lessons; and one
 * deeper still, a past drive or a lesson; over the car or a past drive, the [sheet] raised there. [habits] are the names of what the [coach] may speak about. [lessons] are
 * listed with their last [practices], and [reading] is true while a lesson is read aloud. Away from the car the live
 * screen shows [home], and its engine [check] with it.
 */
@Composable
fun CardiagScreen(
    car: LiveSource, scanning: ScanSource, asked: StateFlow<ScanPress.Wish?>, hearing: Hearing, engine: EngineState, nowMs: () -> Long, live: LiveModel, home: StateFlow<Home?>, check: CheckSource,
    drives: List<PastDrive>, scans: List<PastScan>, sharing: Sharing, place: Place<Replay>, sheet: Sheet?, coach: StateFlow<CoachState>, habits: List<String>,
    lessons: LessonBook, practices: LessonsModel, reading: StateFlow<Boolean>, actions: ScreenActions,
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
        // the scans, the lessons and the list stand at the same depth, as do a scan session, a lesson and a drive, but are different screens
        contentKey = { when (it) { Place.Scan -> -1; Place.Lessons -> -2; is Place.Lesson -> -3; is Place.Session -> -4; else -> it.depth } },
        label = "screen",
    ) { shown ->
        when (shown) {
            Place.Live -> LiveScreen(car, hearing, engine, nowMs, live, home, check, scans.isNotEmpty(), sheet, coach, habits, reading, actions)
            Place.Drives -> kept.SaveableStateProvider("drives") { DrivesScreen(drives, sharing, actions) }
            Place.Scan -> kept.SaveableStateProvider("scans") { ScansScreen(scanning, state, scans, actions) }
            is Place.Session -> ScanScreen(shown, scanning, asked, state, scans, sharing, actions)
            Place.Lessons -> {
                val c = coach.collectAsStateWithLifecycle().value
                kept.SaveableStateProvider("lessons") { LessonsScreen(lessons, practices.practices, { car.snapshot().coolant }, c.lessonId, c.practising, actions) }
            }
            is Place.Lesson -> {
                val c = coach.collectAsStateWithLifecycle().value
                lessons.lesson(shown.id)?.let { LessonScreen(it, c.lessonId, state, reading, actions) }
            }
            is Place.Playing -> {
                val past = drives.firstOrNull { it.info.id == shown.drive.player.drive.id }
                ReplayScreen(shown.drive, past?.shape, past?.coach, state, nowMs, shown.fromCar, sheet == Sheet.DriveDone, reading, actions)
            }
        }
    }
}

/** How things move into place: quickly, then gently, as on the reference page. */
internal fun <T> settle() = tween<T>(280, easing = CubicBezierEasing(.16f, 1f, .3f, 1f))
