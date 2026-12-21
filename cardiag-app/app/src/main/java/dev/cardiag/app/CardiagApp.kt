package dev.cardiag.app

import dev.cardiag.BuildConfig
import android.app.Application
import dev.cardiag.usb.UsbBoards
import android.os.StatFs
import android.os.SystemClock
import dev.cardiag.board.SimBoard
import dev.cardiag.board.readCanlog
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.motion.MotionLog
import dev.cardiag.recording.BoardKeeper
import dev.cardiag.recording.DriveLibrary
import dev.cardiag.recording.DrivePlayer
import dev.cardiag.recording.DriveShapes
import dev.cardiag.recording.Recorder
import dev.cardiag.recording.ScanLibrary
import dev.cardiag.scan.ScanStore
import dev.cardiag.ui.Navigation
import dev.cardiag.ui.Replay
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.words.PhoneMicrophone
import dev.cardiag.words.WordTaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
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
    /** The car, the list of past drives, or one being played; a drive let go of stops being read. */
    val navigation = Navigation<Replay> { it.player.close() }
    private val usb by lazy { UsbBoards(this) }
    val boards by lazy { BoardKeeper(usb, recorder, { ms, then -> scope.launch { delay(ms); then() } }, scanning = { recorder.scan.value.running }) }
    private var leaving: Job? = null

    override fun onCreate() {
        super.onCreate()
        usb.watch(boards::check)
        val motion = MotionLog(this, recorder::motion)
        scope.launch { recorder.state.collect { boards.check() } }
        // a scan keeps the board open in the background, as a drive does
        scope.launch { recorder.scan.map { it.running }.distinctUntilChanged().collect { boards.check() } }
        scope.launch {
            recorder.state.map { it.recording }.distinctUntilChanged().collect { if (it) motion.start() else motion.stop() }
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
    }

    /** Turning the phone or a quick look elsewhere should not stop anything, so this waits a moment. */
    fun inBackground() {
        navigation.playing?.player?.pause()
        words.stop() // Android silences the microphone of an app that cannot be seen
        leaving = scope.launch {
            delay(LET_GO_AFTER_MS)
            if (recorder.state.value.demo) stopSample()
            boards.inFront(false)
        }
    }

    /** Starts playing a past drive. A live car is still listened to, and recorded, meanwhile. */
    fun openDrive(drive: DriveInfo) = navigation.play(Replay(DrivePlayer(drive, store, profile)))

    /** Plays a piece of a real drive through everything a car's messages go through. */
    fun startSample() = recorder.attach(demo = true) {
        SimBoard(sampleDrive(), SystemClock::elapsedRealtime)
    }

    internal fun sampleDrive() = GZIPInputStream(assets.open(SAMPLE_DRIVE)).use { readCanlog(it) }

    fun stopSample() {
        recorder.stop()
        recorder.detach()
    }

    private companion object { const val LET_GO_AFTER_MS = 5_000L }
}
