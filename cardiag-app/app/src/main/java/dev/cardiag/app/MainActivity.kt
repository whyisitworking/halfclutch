package dev.cardiag.app

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.cardiag.R
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.CoachState
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.RecorderState
import dev.cardiag.scan.ScanInfo
import dev.cardiag.ui.CardiagScreen
import dev.cardiag.ui.PipScreen
import dev.cardiag.ui.Place
import dev.cardiag.ui.ScreenActions
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), ScreenActions {
    private val app get() = application as CardiagApp

    // Whatever the answers, the drive is recorded; there is just no notification, or no spoken words.
    private val askBeforeDrive = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { app.recorder.record() }

    /** The mark that waits for words while Android asks about the microphone. */
    private var spokenMark = 0L
    private val askMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { listen() }

    /** Showing the small window over another app. */
    private var inWindow by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        spokenMark = savedInstanceState?.getLong(SPOKEN_MARK) ?: 0
        inWindow = isInPictureInPictureMode
        keepScreenFast(!inWindow)
        setContent {
            // the screen's kept state (where a list was scrolled) outlives the small window
            val kept = rememberSaveableStateHolder()
            if (inWindow) PipScreen(app.recorder, app.coach.state, app.live, SystemClock::elapsedRealtime) else kept.SaveableStateProvider(SCREEN) { Screen() }
        }
        // from Android 12 the window opens by itself on leaving, so it is told beforehand whether it may
        if (Build.VERSION.SDK_INT >= 31 && hasWindow) lifecycleScope.launch {
            combine(app.recorder.state, app.coach.state, ::knownCar).distinctUntilChanged().collect { setPictureInPictureParams(windowParams(it)) }
        }
    }

    /** Some phones have no small window at all; then it is never asked for. */
    private val hasWindow by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }

    /** Only the known car, connected, keeps Halfclutch going in a small window; never a lesson's example. */
    private fun knownCar(r: RecorderState, c: CoachState) = r.connected && !r.demo && c.known == true

    private fun windowParams(auto: Boolean): PictureInPictureParams {
        val mark = PendingIntent.getBroadcast(this, 0, Intent(this, MarkReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        val action = RemoteAction(Icon.createWithResource(this, R.drawable.ic_mark), "Mark moment", "Mark moment", mark)
        return PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).setActions(listOf(action)).apply {
            if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(auto)
        }.build()
    }

    /** Before Android 12 the window is opened by hand, as the user leaves. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && hasWindow && knownCar(app.recorder.state.value, app.coach.state.value)) enterPictureInPictureMode(windowParams(true))
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inWindow = isInPictureInPictureMode
        keepScreenFast(!inWindow)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(SPOKEN_MARK, spokenMark)
    }

    override fun onStart() {
        super.onStart()
        app.inFront()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) app.inBackground()
    }

    /** The board was plugged in while the app was open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        app.boards.check()
    }

    /** The first drive recorded by hand asks for everything it can use, while the car is most likely still parked. */
    override fun record() {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { !may(it) && !asked.getBoolean(it, false) }
        if (wanted.isEmpty()) return app.recorder.record()
        asked.edit { wanted.forEach { putBoolean(it, true) } }
        askBeforeDrive.launch(wanted.toTypedArray())
    }

    private val asked get() = getPreferences(MODE_PRIVATE)
    private fun may(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    @Composable
    private fun Screen() {
        val state by app.recorder.state.collectAsStateWithLifecycle()
        val hearing by app.words.state.collectAsStateWithLifecycle()
        val drives by app.library.drives.collectAsStateWithLifecycle()
        val sharing by app.shares.state.collectAsStateWithLifecycle()
        val scans by app.scans.scans.collectAsStateWithLifecycle()
        val place by app.navigation.place.collectAsStateWithLifecycle()
        CardiagScreen(app.recorder, app.recorder, app.scanPress.wish, hearing, app.engine, SystemClock::elapsedRealtime, app.live, app.check, drives, scans, sharing, place, app.coach.state,
            app.lessons, app.reader.reading, actions = this)
    }

    override fun allowAdapter() = app.boards.ask()

    override fun mark() {
        // while the driver is being listened to, a press says they are done
        if (!app.words.finish() && !app.recorder.state.value.paused) app.recorder.mark()
    }

    override fun markAndListen(heldMs: Long) {
        if (app.words.finish() || app.recorder.state.value.paused) return
        spokenMark = SystemClock.elapsedRealtime() - heldMs
        app.recorder.mark(spokenMark)
        if (may(Manifest.permission.RECORD_AUDIO)) listen() else askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
    }

    /** To what is said about [spokenMark]. */
    private fun listen() = app.words.listen(spokenMark)

    override fun stopRecording() = app.stopRecording()

    override fun open(drive: DriveInfo) = app.openDrive(drive)

    override fun openSaved(id: String) {
        val drive = app.library.drives.value.firstOrNull { it.info.id == id }?.info
        // it may still be closing; History will have it in a moment
        if (drive == null) app.navigation.showDrives() else app.openDrive(drive)
        app.live.opened()
    }

    override fun play(moment: Long?) {
        val drive = app.navigation.shown ?: return
        if (app.coach.state.value.talks) app.voice.ready()
        if (app.navigation.play()) drive.playFrom(moment)
    }

    override fun openDrives() = app.navigation.showDrives()

    override fun openScan() {
        app.navigation.showScan()
        app.scans.refresh()
    }

    override fun openScanSession(scan: String?) {
        app.navigation.showSession(scan)
    }

    /** The press is kept outside the screen (ScanPress), so the screen shown again never asks a second time. */
    override fun newScanSession() {
        // pressed only where the new session is shown: a tap that arrives elsewhere (with Back) asks for nothing
        if (app.navigation.showSession(null)) app.scanPress.press(null)
    }

    /** Play or the long sweep, pressed only while a session is shown: a click that lands after leaving it asks for nothing. */
    override fun askScan(scan: String?, longSweep: Boolean) {
        if (app.navigation.place.value is Place.Session) app.scanPress.press(scan, longSweep)
    }

    override fun answerScan(parked: Boolean, engineRunning: Boolean) = app.scanPress.answer(parked, engineRunning)

    override fun pauseScan() = app.recorder.pauseScan()

    /** A scan whose files are being written is refused by ScanStore.export, and said to be in use. */
    override fun shareScan(scan: ScanInfo) {
        lifecycleScope.launch { app.shares.prepareScan(scan)?.let { startActivity(it) } }
    }

    /** Leaving a lesson stops its reading, and leaving a drive being played, the drive. */
    override fun back() {
        app.reader.stop()
        app.navigation.playing?.rest()
        // at the car there is only an example to end; without one, stopping it would let go of the adapter
        if (!app.navigation.back() && app.recorder.state.value.demo) app.stopExample()
    }

    override fun openCoach() = app.navigation.showCoach()

    override fun openLesson(id: String) = app.navigation.openLesson(id)

    override fun listen(text: String) = app.reader.read(text)

    override fun stopListening() = app.reader.stop()

    override fun tellWhy(on: Boolean) = app.coach(whys = on)

    override fun talkAbout(lesson: String, on: Boolean) = app.coach(focus = app.coach.state.value.focus.let { if (on) it + lesson else it - lesson })

    /** Back, which ends the example, returns to the lesson's page. */
    override fun playExample(asset: String) {
        app.reader.stop()
        app.navigation.playExample()
        app.startExample(asset)
    }

    override fun coach(mode: CoachMode) = app.coach(mode = mode)

    override fun share(drive: DriveInfo) {
        lifecycleScope.launch { app.shares.prepare(drive)?.let { startActivity(it) } }
    }

    /** Before Android 10 the Downloads folder is asked for. */
    private val askStorage = registerForActivityResult(ActivityResultContracts.RequestPermission()) { app.navigation.shown?.let { save(it.player.drive) } }

    override fun download(drive: DriveInfo) {
        if (Build.VERSION.SDK_INT < 29 && !may(Manifest.permission.WRITE_EXTERNAL_STORAGE)) askStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else save(drive)
    }

    private fun save(drive: DriveInfo) = app.download(drive)

    private val askNotices = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** Turned on by hand is the time to ask to show that it records; a drive that begins by itself asks nothing. */
    override fun autoRecord(on: Boolean) {
        app.autoRecord(on)
        if (!on || Build.VERSION.SDK_INT < 33) return
        val notices = Manifest.permission.POST_NOTIFICATIONS
        if (may(notices) || asked.getBoolean(notices, false)) return
        asked.edit { putBoolean(notices, true) }
        askNotices.launch(notices)
    }

    private companion object {
        const val SPOKEN_MARK = "spoken_mark"
        const val SCREEN = "screen"
    }
}

/** Mark moment in the small window: a short press's mark, with no words. */
class MarkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as CardiagApp).recorder.mark()
    }
}
