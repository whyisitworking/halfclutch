package dev.cardiag.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.cardiag.drive.DriveInfo
import dev.cardiag.scan.ScanInfo
import dev.cardiag.ui.CardiagScreen
import dev.cardiag.ui.MainAction
import dev.cardiag.ui.Place
import dev.cardiag.ui.ScreenActions
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), ScreenActions {
    private val app get() = application as CardiagApp

    // Whatever the answers, the drive is recorded; there is just no notification, or no spoken words.
    private val askBeforeDrive = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { app.recorder.record() }

    /** The mark that waits for words while Android asks about the microphone. */
    private var spokenMark = 0L
    private val askMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { app.words.listen(spokenMark) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        spokenMark = savedInstanceState?.getLong(SPOKEN_MARK) ?: 0
        setContent { Screen() }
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

    /** The first drive asks for everything it can use, while the car is most likely still parked. */
    private fun record() {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { !may(it) && !asked.getBoolean(it, false) }
        if (wanted.isEmpty() || app.recorder.state.value.demo) return app.recorder.record()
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
        // one step back at a time; the sample is one step deeper than the car, and Back ends it, saving it if it was being recorded
        BackHandler(enabled = place != Place.Live || state.demo) { back() }
        CardiagScreen(app.recorder, app.recorder, hearing, app.engine, SystemClock::elapsedRealtime, drives, scans, sharing, place, actions = this)
    }

    override fun press(action: MainAction) {
        when (action) {
            MainAction.SAMPLE -> app.startSample()
            MainAction.ALLOW -> app.boards.ask()
            MainAction.RECORD -> record()
            // while the driver is being listened to, a press says they are done
            MainAction.MARK -> if (!app.words.finish()) app.recorder.mark()
            MainAction.END_DRIVE -> app.recorder.stop()
            MainAction.WAIT -> Unit
        }
    }

    override fun markAndListen(heldMs: Long) {
        if (app.words.finish()) return
        spokenMark = SystemClock.elapsedRealtime() - heldMs
        app.recorder.mark(spokenMark)
        if (may(Manifest.permission.RECORD_AUDIO)) app.words.listen(spokenMark) else askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
    }

    override fun stopRecording() = app.recorder.stop()

    override fun open(drive: DriveInfo) = app.openDrive(drive)

    override fun openDrives() = app.navigation.showDrives()

    override fun openScan() {
        app.navigation.showScan()
        app.scans.refresh()
    }

    override fun startScan(parked: Boolean?, engineRunning: Boolean?) = app.recorder.startScan(parked, engineRunning)

    override fun pauseScan() = app.recorder.pauseScan()

    /** Never a scan whose files are still being written (ScanStore.export). */
    override fun shareScan(scan: ScanInfo) {
        if (scan.id == app.recorder.scan.value.open) return
        lifecycleScope.launch { app.shares.prepareScan(scan)?.let { startActivity(it) } }
    }

    override fun back() {
        if (!app.navigation.back()) app.stopSample()
    }

    override fun share(drive: DriveInfo) {
        lifecycleScope.launch { app.shares.prepare(drive)?.let { startActivity(it) } }
    }

    private companion object { const val SPOKEN_MARK = "spoken_mark" }
}
