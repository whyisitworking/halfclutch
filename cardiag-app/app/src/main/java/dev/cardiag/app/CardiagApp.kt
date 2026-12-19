package dev.cardiag.app

import android.app.Application
import android.os.StatFs
import android.os.SystemClock
import dev.cardiag.BuildConfig
import dev.cardiag.board.SimBoard
import dev.cardiag.board.readCanlog
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.MotionLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.GZIPInputStream

/** Recorded traffic for the demo, gzipped. */
internal const val DEMO_TRAFFIC = "demo.canlog"

/** Holds what must outlive the screens: the recorder, the drives and the board. */
class CardiagApp : Application() {
    private val scope: CoroutineScope = MainScope()
    lateinit var store: DriveStore
        private set
    lateinit var recorder: Recorder
        private set
    lateinit var boards: UsbBoards
        private set
    private var lettingGo: Job? = null

    override fun onCreate() {
        super.onCreate()
        val drives = File(filesDir, "drives").apply { mkdirs() }
        store = DriveStore(drives, BuildConfig.VERSION_NAME) { StatFs(drives.path).availableBytes }
        val profile = CarProfile.load(assets.open("verna.json").bufferedReader().use { it.readText() })
        // elapsedRealtime never jumps, whatever happens to the phone's clock or time zone
        recorder = Recorder(store, profile, SystemClock::elapsedRealtime, System::currentTimeMillis)
        boards = UsbBoards(this, recorder).apply { start() }
        val motion = MotionLog(this, recorder::motion)
        scope.launch {
            recorder.state.map { it.recording }.distinctUntilChanged().collect { if (it) motion.start() else motion.stop() }
        }
        scope.launch {
            // Android allows this kind of service only with a real device, so a demo records only while the app is open
            recorder.state.map { it.recording && !it.demo }.distinctUntilChanged().collect { if (it) RecordingService.start(this@CardiagApp) }
        }
    }

    fun inFront() {
        lettingGo?.cancel()
        boards.connect()
    }

    /** Nobody is looking: unless a drive is being recorded, stop listening after a moment. */
    fun inBackground() {
        lettingGo = scope.launch {
            delay(LET_GO_AFTER_MS)
            if (recorder.state.value.demo) stopDemo() else boards.letGo()
        }
    }

    fun startDemo() {
        scope.launch {
            val lines = withContext(Dispatchers.IO) { GZIPInputStream(assets.open(DEMO_TRAFFIC)).use { readCanlog(it) } }
            recorder.attach(SimBoard(lines, SystemClock::elapsedRealtime), demo = true)
        }
    }

    fun stopDemo() {
        recorder.stop()
        recorder.detach()
    }

    private companion object { const val LET_GO_AFTER_MS = 5_000L }
}
