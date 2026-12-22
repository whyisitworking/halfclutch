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
import dev.cardiag.check.CheckState
import dev.cardiag.check.EngineCheck
import dev.cardiag.coach.Coach
import dev.cardiag.coach.CoachFiling
import dev.cardiag.coach.KeptLesson
import dev.cardiag.coach.Kind
import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.LessonChoice
import dev.cardiag.coach.LessonStore
import dev.cardiag.coach.Reader
import dev.cardiag.coach.RuleBook
import dev.cardiag.coach.SummaryStore
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.files.Canlog
import dev.cardiag.motion.MotionLog
import dev.cardiag.recording.BoardKeeper
import dev.cardiag.recording.DriveLibrary
import dev.cardiag.recording.DrivePlayer
import dev.cardiag.recording.DriveShapes
import dev.cardiag.recording.Link
import dev.cardiag.recording.Recorder
import dev.cardiag.recording.ScanLibrary
import dev.cardiag.recording.ScanPress
import dev.cardiag.recording.Wanted
import dev.cardiag.scan.ScanStore
import dev.cardiag.ui.Formats
import dev.cardiag.ui.HomeModel
import dev.cardiag.ui.LessonsModel
import dev.cardiag.ui.LiveModel
import dev.cardiag.ui.Navigation
import dev.cardiag.ui.Place
import dev.cardiag.ui.Replay
import dev.cardiag.ui.ScanSessionLink
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.voice.PhononVoice
import dev.cardiag.words.PhoneMicrophone
import dev.cardiag.words.WordTaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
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
    val recorder by lazy { Recorder(store, profile, SystemClock::elapsedRealtime, System::currentTimeMillis, scanStore) }
    val words by lazy { WordTaker(recorder, PhoneMicrophone(this)) }
    val library by lazy { DriveLibrary(store, DriveShapes(store, profile), recorder.state, scope, Dispatchers.IO) }
    val scans by lazy { ScanLibrary(scanStore, recorder.scan, recorder.state, recorder::broadcastIds, scope, Dispatchers.IO) }
    val shares by lazy { DriveShares(this, store, profile, scanStore) }
    val engine by lazy { EngineState(recorder, isConnected = { recorder.state.value.connected }) }
    private val book by lazy { RuleBook.load() }
    /** The names of the habits the coach may speak about, for its sheet. */
    val spokenHabits by lazy { book.rules.filter { it.kind == Kind.SPOKEN && !it.lessonOnly }.map { it.name } }
    val voice by lazy { PhononVoice(this, book.voiceFile) }
    val lessons by lazy { LessonBook.load() }
    /** The coach keeps each lesson's last practice here; the lessons list only reads it. */
    val lessonStore by lazy { LessonStore(File(filesDir, "lessons.json")) }
    /** Reads a lesson aloud while parked. */
    val reader by lazy { Reader(voice) }
    val coach by lazy { Coach(
        profile, book, lessons, SummaryStore(File(filesDir, "coach-summary.json")), lessonStore,
        voice, SystemClock::elapsedRealtime, Formats.phoneClock(this), System::currentTimeMillis,
    ) }
    /** The car, the list of past drives, or one being played; a drive let go of stops being read. */
    val navigation = Navigation<Replay> { it.player.close() }
    /** What the live screen remembers for a while. */
    val live = LiveModel(SystemClock::elapsedRealtime)
    /** The last drive, for the live screen away from the car, and the lessons' last practices; both read off the main thread. */
    val home by lazy { HomeModel(library.drives, { store.list().any { !it.demo } }, { id -> store.marks(id).filter { it.by == "you" }.map { it.tMs } }, scope, Dispatchers.IO) }
    /** What the engine answered about problems. Nothing asks it yet: the real check goes here (D63, D64). */
    val check: CheckSource = NoCheckYet
    val practices by lazy { LessonsModel(lessons, lessonStore::last, coach.state.map { it.lessonId }, navigation.place.map { it == Place.Lessons }, scope, Dispatchers.IO) }
    /** A press of New scan session, play or Start long sweep waiting for the car; kept here so no screen asks twice (D49, D54). */
    val scanPress by lazy { ScanPress({ recorder.scan.value }, SystemClock::elapsedRealtime, recorder::startScan) }
    private val usb by lazy { UsbBoards(this) }
    val boards by lazy { BoardKeeper(usb, recorder, { ms, then -> scope.launch { delay(ms); then() } }) }
    private var leaving: Job? = null

    override fun onCreate() {
        super.onCreate()
        usb.watch(boards::check)
        recorder.coach = coach
        recorder.coachFlags = { coach.state.value.flags }
        scope.launch { combine(recorder.state, coach.state, check.check, live::follow).collect() }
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
        scope.launch {
            val prefs = getSharedPreferences("coach", Context.MODE_PRIVATE)
            val choice = LessonChoice(object : KeptLesson {
                override fun read() = prefs.getString(LESSON, null)
                override fun keep(id: String) = prefs.edit { putString(LESSON, id) }
                override fun forget() = prefs.edit { remove(LESSON) }
            })
            choice.restored()?.let(coach::lesson)
            coach.state.map { it.lessonId }.distinctUntilChanged().collect(choice::chosen)
        }
        scope.launch {
            // the coach's drive and the recording may each end first; what the coach said goes to the drive recorded with it
            combine(coach.state, recorder.state.map { it.driveId }.distinctUntilChanged(), ::Pair)
                .runningFold(CoachFiling()) { filing, (c, id) -> filing.next(c, id) }
                .collect { filing -> filing.save?.let { (drive, said) -> launch(Dispatchers.IO) { store.saveCoach(drive, said); library.refresh() } } }
        }
        // however a lesson's example ends (Back, the app left), it returns to its page; a real board
        // taking its place, being opened or read or refused, keeps the car in front
        scope.launch {
            recorder.state.distinctUntilChangedBy { it.demo }.collect {
                if (!it.demo) navigation.exampleEnded(board = it.link != Link.NONE && it.link != Link.NEEDS_PERMISSION)
            }
        }
        val scanLink = ScanSessionLink(scanPress, navigation)
        scope.launch { combine(recorder.scan, navigation.place, scanLink::step).collect() }
        // a scan keeps the board open in the background, as a drive does
        scope.launch { boards.watch(recorder.scan) }
        scope.launch {
            combine(recorder.state, coach.state, Wanted::motion).distinctUntilChanged().collect { if (it) motion.start() else motion.stop() }
        }
        scope.launch {
            combine(recorder.state, recorder.scan, Wanted::service).distinctUntilChanged().collect { if (it) RecordingService.start(this@CardiagApp) }
        }
    }

    fun inFront() {
        leaving?.cancel()
        boards.inFront(true)
        coach.inFront(true)
    }

    /** Turning the phone or a quick look elsewhere should not stop anything, so this waits a moment. */
    fun inBackground() {
        navigation.playing?.player?.pause()
        reader.stop()
        words.stop() // Android silences the microphone of an app that cannot be seen
        leaving = scope.launch {
            delay(LET_GO_AFTER_MS)
            if (recorder.state.value.demo) stopExample()
            boards.inFront(false)
            coach.inFront(false)
        }
    }

    /** Starts playing a past drive. A live car is still listened to, and recorded, meanwhile. */
    fun openDrive(drive: DriveInfo) = navigation.play(Replay(DrivePlayer(drive, store, profile)))

    /** Plays a lesson's example, a piece of a real drive in [asset], through everything a car's messages go through. Its screen has no sheet. */
    fun startExample(asset: String) {
        navigation.shownOtherwise()
        recorder.attach(demo = true) { SimBoard(pieceOfDrive(asset), SystemClock::elapsedRealtime) }
    }

    internal fun pieceOfDrive(asset: String) = GZIPInputStream(assets.open(asset)).use { Canlog.read(it) }

    fun stopExample() = recorder.detach()

    /** Ends the drive. Whoever is speaking about a moment is done, and what they said is kept, as when they say so. */
    fun stopRecording() {
        words.finish()
        recorder.stop()
    }

    private object NoCheckYet : CheckSource {
        override val check = MutableStateFlow(CheckState.Waiting)
        override val lastCheck = MutableStateFlow<EngineCheck?>(null)
    }

    private companion object {
        const val LET_GO_AFTER_MS = 5_000L
        const val TICK_MS = 250L
        const val LESSON = "lesson"
    }
}
