package dev.cardiag.app

import dev.cardiag.BuildConfig
import android.app.Application
import dev.cardiag.usb.UsbBoards
import android.content.Context
import androidx.core.content.edit
import android.os.StatFs
import android.os.SystemClock
import dev.cardiag.board.SimBoard
import dev.cardiag.car.CarProfile
import dev.cardiag.check.CheckSource
import dev.cardiag.check.CheckStore
import dev.cardiag.coach.Coach
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Reader
import dev.cardiag.coach.Retelling
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.files.Canlog
import dev.cardiag.motion.MotionLog
import dev.cardiag.recording.BoardKeeper
import dev.cardiag.recording.DriveLibrary
import dev.cardiag.recording.DrivePlayer
import dev.cardiag.recording.DriveRemarks
import dev.cardiag.recording.DriveShapes
import dev.cardiag.recording.Link
import dev.cardiag.recording.Recorder
import dev.cardiag.recording.ScanLibrary
import dev.cardiag.recording.ScanPress
import dev.cardiag.recording.Wanted
import dev.cardiag.scan.ScanStore
import dev.cardiag.ui.LiveModel
import dev.cardiag.ui.Navigation
import dev.cardiag.ui.Replay
import dev.cardiag.ui.ScanSessionLink
import dev.cardiag.ui.engine.CarViewChoice
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.voice.PhononVoice
import dev.cardiag.words.PhoneMicrophone
import dev.cardiag.words.WordTaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.util.zip.GZIPInputStream

/** Builds what must outlive the screens, and connects it to Android. Everything is put together here and nowhere else. */
class CardiagApp : Application() {
    private val scope: CoroutineScope = MainScope()
    private val profile by lazy { CarProfile.verna() }
    private val store by lazy {
        val drives = File(filesDir, "drives").apply { mkdirs() }
        DriveStore(drives, BuildConfig.VERSION_NAME) { StatFs(drives.path).availableBytes }
    }
    /** Beside the drives' root, not inside it, so that the drives' list never meets a scan. */
    private val scanStore by lazy { ScanStore(File(filesDir, "scans").apply { mkdirs() }) }

    // elapsedRealtime never jumps, whatever happens to the phone's clock or time zone
    val recorder by lazy {
        Recorder(store, profile, SystemClock::elapsedRealtime, System::currentTimeMillis, scanStore, CheckStore(File(filesDir, "engine-check.json")))
    }
    /** Whether the engine keeps any problems, for the screens. */
    val check: CheckSource get() = recorder
    val words by lazy { WordTaker(recorder, PhoneMicrophone(this)) }
    val library by lazy { DriveLibrary(store, DriveShapes(store, profile), DriveRemarks(store, profile), recorder.state, scope, Dispatchers.IO) }
    val scans by lazy { ScanLibrary(scanStore, recorder.scan, recorder.state, recorder::broadcastIds, scope, Dispatchers.IO) }
    val shares by lazy { DriveShares(this, store, profile, scanStore) }
    val engine by lazy { EngineState(recorder, isConnected = { recorder.state.value.connected }, view = CarViewChoice(settings.getString(CAR_VIEW, null)) { settings.edit { putString(CAR_VIEW, it) } }) }
    val voice by lazy { PhononVoice(this, VOICE) }
    val lessons by lazy { LessonBook.load() }
    /** Reads a lesson aloud while parked. */
    val reader by lazy { Reader(voice) }
    val coach by lazy { Coach(voice, SystemClock::elapsedRealtime) }
    /** Where the user is; a drive let go of stops being read, and speaking. */
    val navigation = Navigation<Replay> { it.close() }
    /** What the live screen remembers for a while. */
    val live by lazy { LiveModel(SystemClock::elapsedRealtime) { coach.dots } }
    /** A press of New scan session, play or Start long sweep waiting for the car; kept here so no screen asks twice (D49, D54). */
    val scanPress by lazy { ScanPress({ recorder.scan.value }, SystemClock::elapsedRealtime, recorder::startScan) }
    private val usb by lazy { UsbBoards(this) }
    val boards by lazy { BoardKeeper(usb, recorder, { ms, then -> scope.launch { delay(ms); then() } }) }
    private var leaving: Job? = null

    override fun onCreate() {
        super.onCreate()
        usb.watch(boards::check)
        recorder.coach = coach
        coach.settings(coachMode(), coachLessons(), settings.getBoolean(WHYS, false))
        recorder.autoRecord(settings.getBoolean(AUTO, true))
        live.untold = !settings.getBoolean(TOLD, false)
        scope.launch { combine(recorder.state, coach.state, check.check, live::follow).collect() }
        scope.launch {
            // once a drive has recorded itself, the driver knows that they do
            recorder.state.first { it.byItself }
            settings.edit { putBoolean(TOLD, true) }
        }
        val motion = MotionLog(this, recorder::motion) { tMs, v ->
            // a phone without a gyroscope tells the coach nothing about turning
            if (!v[0].isNaN() && !v[3].isNaN()) coach.motion(tMs, v[0], v[1], v[2], v[3], v[4], v[5])
        }
        scope.launch { words.state.map { it.listening }.distinctUntilChanged().collect(coach::listening) }
        scope.launch(Dispatchers.IO) {
            combine(recorder.state, coach.state, Wanted::coachClock).distinctUntilChanged().collectLatest {
                while (it) { coach.tick(); delay(TICK_MS) }
            }
        }
        // however a lesson's example ends (Back, the app left), it returns to its page; a real board
        // taking its place, being opened or read or refused, keeps the car in front
        scope.launch {
            recorder.state.distinctUntilChangedBy { it.demo }.collect {
                if (!it.demo) navigation.exampleEnded(board = it.link != Link.NONE && it.link != Link.NEEDS_PERMISSION)
            }
        }
        scope.launch { shares.forgetting() }
        val scanLink = ScanSessionLink(scanPress, navigation)
        scope.launch { combine(recorder.scan, navigation.place, scanLink::step).collect() }
        // a scan keeps the board open in the background, as a drive does
        scope.launch { boards.watch(recorder.scan) }
        scope.launch {
            recorder.state.map(Wanted::motion).distinctUntilChanged().collect { if (it) motion.start() else motion.stop() }
        }
        scope.launch {
            combine(recorder.state, recorder.scan, boards.waiting, Wanted::service).distinctUntilChanged().collect { if (it) RecordingService.start(this@CardiagApp) }
        }
    }

    fun inFront() {
        leaving?.cancel()
        boards.inFront(true)
        coach.inFront(true)
    }

    /** Turning the phone or a quick look elsewhere should not stop anything, so this waits a moment. */
    fun inBackground() {
        navigation.playing?.rest()
        reader.stop()
        words.stop() // Android silences the microphone of an app that cannot be seen
        leaving = scope.launch {
            delay(LET_GO_AFTER_MS)
            if (recorder.state.value.demo) stopExample()
            boards.inFront(false)
            coach.inFront(false)
        }
    }

    /** Opens a past drive's page, ready to be played. A live car is still listened to, and recorded, meanwhile. */
    fun openDrive(drive: DriveInfo) = navigation.open(Replay(DrivePlayer(drive, store, profile), Retelling(voice)))

    /** The coach's mode, the lessons it talks about, and whether it says why: kept for the next time, and one for every screen (D66, D76). */
    fun coach(mode: CoachMode = coach.state.value.mode, focus: Set<String> = coach.state.value.focus, whys: Boolean = coach.state.value.whys) {
        settings.edit { putString(MODE, mode.name); putStringSet(LESSONS, focus); putBoolean(WHYS, whys) }
        if (mode != coach.state.value.mode) live.coachSet()
        coach.settings(mode, focus, whys)
    }

    /** What the coach did when the app last ran. */
    private fun coachMode() = CoachMode.of(settings.getString(MODE, null), if (settings.contains(ON)) settings.getBoolean(ON, false) else null, settings.getBoolean(SILENT, false))

    /** What it talked about: before there could be several, one lesson or everything. */
    private fun coachLessons(): Set<String> {
        val all = lessons.lessons.map { it.id }.toSet()
        settings.getStringSet(LESSONS, null)?.let { return it intersect all }
        return settings.getString(LESSON, null)?.takeIf { it in all }?.let(::setOf) ?: all
    }

    /** Saves [drive] in the phone's Downloads folder, whatever becomes of the screen meanwhile. */
    fun download(drive: DriveInfo) { scope.launch { shares.download(drive) } }

    /** Whether a drive records itself: kept for the next time (D71). */
    fun autoRecord(on: Boolean) {
        settings.edit { putBoolean(AUTO, on) }
        live.autoSet()
        recorder.autoRecord(on)
    }

    private val settings get() = getSharedPreferences("coach", Context.MODE_PRIVATE)

    /** Plays a lesson's example, a piece of a real drive in [asset], through everything a car's messages go through. */
    fun startExample(asset: String) {
        recorder.attach(demo = true) { SimBoard(pieceOfDrive(asset), SystemClock::elapsedRealtime) }
    }

    internal fun pieceOfDrive(asset: String) = GZIPInputStream(assets.open(asset)).use { Canlog.read(it) }

    fun stopExample() = recorder.detach()

    /** Ends the drive. Whoever is speaking about a moment is done, and what they said is kept, as when they say so. */
    fun stopRecording() {
        words.finish()
        recorder.stop()
    }

    private companion object {
        /** The coach's voice, a file in the model's folder of voices. */
        const val VOICE = "0zLApsZfVLLNaEGl.safetensors"
        const val LET_GO_AFTER_MS = 5_000L
        const val TICK_MS = 250L
        const val MODE = "mode"
        const val LESSONS = "lessons"
        const val WHYS = "whys"
        // as they were kept before the three modes
        const val ON = "on"
        const val SILENT = "silent"
        const val LESSON = "lesson"
        const val AUTO = "auto-record"
        const val CAR_VIEW = "carView"
        const val TOLD = "told-auto-record"
    }
}
