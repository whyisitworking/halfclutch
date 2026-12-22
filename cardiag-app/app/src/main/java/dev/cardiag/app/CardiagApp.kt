package dev.cardiag.app

import dev.cardiag.BuildConfig
import android.app.Application
import android.text.format.DateFormat
import dev.cardiag.usb.UsbBoards
import android.content.Context
import androidx.core.content.edit
import android.os.StatFs
import android.os.SystemClock
import dev.cardiag.board.SimBoard
import dev.cardiag.car.CarProfile
import dev.cardiag.coach.Coach
import dev.cardiag.coach.CoachLink
import dev.cardiag.coach.Kind
import dev.cardiag.coach.LessonBook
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
import dev.cardiag.scan.ScanStore
import dev.cardiag.ui.LessonsModel
import dev.cardiag.ui.LiveModel
import dev.cardiag.ui.Navigation
import dev.cardiag.ui.Place
import dev.cardiag.ui.Replay
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.voice.PhononVoice
import dev.cardiag.words.PhoneMicrophone
import dev.cardiag.words.WordTaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.launch
import java.io.File
import java.util.Date
import java.util.zip.GZIPInputStream

/** 77 seconds of a real drive, gzipped, cut where it ends as it begins (samples/README.md). */
internal const val SAMPLE_DRIVE = "sample.canlog"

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
        voice, SystemClock::elapsedRealtime, ::clockText, System::currentTimeMillis,
    ) }
    /** The car, the list of past drives, or one being played; a drive let go of stops being read. */
    val navigation = Navigation<Replay> { it.player.close() }
    /** What the live screen holds for a moment, and the lessons' last practices, read off the main thread. */
    val live = LiveModel(SystemClock::elapsedRealtime)
    val practices by lazy { LessonsModel(lessons, lessonStore::last, coach.state.map { it.lessonId }, scope, Dispatchers.IO) }
    /** A press of New scan session, play or Start long sweep waiting for the car; kept here so no screen asks twice (D49, D54). */
    val scanPress by lazy { ScanPress({ recorder.scan.value }, SystemClock::elapsedRealtime, recorder::startScan) }
    private val usb by lazy { UsbBoards(this) }
    val boards by lazy { BoardKeeper(usb, recorder, { ms, then -> scope.launch { delay(ms); then() } }, scanning = { recorder.scan.value.running }) }
    private var leaving: Job? = null

    override fun onCreate() {
        super.onCreate()
        usb.watch(boards::check)
        recorder.coach = coach
        recorder.coachFlags = { coach.state.value.flags }
        val motion = MotionLog(this, recorder::motion) { tMs, v ->
            // a phone without a gyroscope tells the coach nothing about turning
            if (!v[0].isNaN() && !v[3].isNaN()) coach.motion(tMs, v[0], v[1], v[2], v[3], v[4], v[5])
        }
        scope.launch { words.state.map { it.listening }.distinctUntilChanged().collect(coach::listening) }
        scope.launch(Dispatchers.IO) {
            // The coach sees the messages stop, and keeps its file, while a board is there or a drive has not ended.
            // A cable pulled out is only silence to it, so plugging back in at once is the same drive.
            combine(recorder.state, coach.state) { r, c -> r.connected || c.driving }.distinctUntilChanged().collectLatest {
                while (it) { coach.tick(); delay(TICK_MS) }
            }
        }
        scope.launch {
            // The chosen lesson is kept for the next start, until the coach lets go of it at the end of a drive.
            // Nothing is forgotten before it is first chosen or restored, which is why null alone does not remove it.
            val prefs = getSharedPreferences("coach", Context.MODE_PRIVATE)
            prefs.getString(LESSON, null)?.let(coach::lesson)
            var kept = false
            coach.state.map { it.lessonId }.distinctUntilChanged().collect { id ->
                if (id != null) prefs.edit { putString(LESSON, id) } else if (kept) prefs.edit { remove(LESSON) }
                kept = id != null
            }
        }
        scope.launch {
            // the coach's drive and the recording may each end first; what the coach said goes to the drive recorded with it
            combine(coach.state, recorder.state.map { it.driveId }.distinctUntilChanged(), ::Pair)
                .runningFold(CoachLink()) { link, (c, id) -> link.next(c, id) }
                .collect { link -> link.save?.let { (drive, said) -> launch(Dispatchers.IO) { store.saveCoach(drive, said); library.refresh() } } }
        }
        // however the sample drive ends (Back, the app left), a lesson's example returns to its page; a real board
        // taking its place, being opened or read or refused, keeps the car in front
        scope.launch {
            recorder.state.distinctUntilChangedBy { it.demo }.collect {
                if (!it.demo) navigation.exampleEnded(board = it.link != Link.NONE && it.link != Link.NEEDS_PERMISSION)
            }
        }
        scope.launch {
            // the press waiting for the car is met or dropped as the car changes, and dropped when the scan is left;
            // a new session shown takes the id of the scan it began
            combine(recorder.scan, navigation.place, ::Pair).collect { (s, place) ->
                if (place is Place.Session) scanPress.step(s) else scanPress.drop()
                if (s.running) s.id?.let(navigation::sessionStarted)
            }
        }
        scope.launch { recorder.state.collect { boards.check() } }
        // a scan keeps the board open in the background, as a drive does
        scope.launch { recorder.scan.map { it.running }.distinctUntilChanged().collect { boards.check() } }
        scope.launch {
            // the coach watches the phone while it is on, or a lesson is chosen, and the car is there; rows are saved only while recording
            combine(recorder.state, coach.state) { r, c -> r.recording || ((c.on || c.lessonId != null) && r.connected && !r.demo) }
                .distinctUntilChanged().collect { if (it) motion.start() else motion.stop() }
        }
        scope.launch {
            // Android allows this kind of service only with a real device, so a sample records only while the app is open
            combine(recorder.state, recorder.scan) { r, s -> (r.recording && !r.demoDrive) || (s.running && !r.demo) }
                .distinctUntilChanged().collect { if (it) RecordingService.start(this@CardiagApp) }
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
            if (recorder.state.value.demo) stopSample()
            boards.inFront(false)
            coach.inFront(false)
        }
    }

    /** Starts playing a past drive. A live car is still listened to, and recorded, meanwhile. */
    fun openDrive(drive: DriveInfo) = navigation.play(Replay(DrivePlayer(drive, store, profile)))

    /** Plays a piece of a real drive, [asset], through everything a car's messages go through. */
    fun startSample(asset: String = SAMPLE_DRIVE) = recorder.attach(demo = true) {
        SimBoard(sampleDrive(asset), SystemClock::elapsedRealtime)
    }

    internal fun sampleDrive(asset: String = SAMPLE_DRIVE) = GZIPInputStream(assets.open(asset)).use { Canlog.read(it) }

    fun stopSample() {
        recorder.stop()
        recorder.detach()
    }

    /** The phone's own time of day, in its 12- or 24-hour style, at an elapsedRealtime moment. */
    private fun clockText(ms: Long): String =
        DateFormat.getTimeFormat(this).format(Date(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - ms)))

    private companion object {
        const val LET_GO_AFTER_MS = 5_000L
        const val TICK_MS = 250L
        const val LESSON = "lesson"
    }
}
