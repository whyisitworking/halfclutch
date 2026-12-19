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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.cardiag.drive.DriveInfo
import dev.cardiag.ui.LiveScreen
import dev.cardiag.ui.MainAction
import dev.cardiag.ui.ScreenActions
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), ScreenActions {
    private val app get() = application as CardiagApp

    // Whatever the answer, the drive is recorded; without it there is just no notification.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { app.recorder.record() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { Screen() }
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

    private fun record() {
        val ask = Build.VERSION.SDK_INT >= 33 && !app.recorder.state.value.demo &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getPreferences(MODE_PRIVATE).getBoolean(ASKED, false)
        if (!ask) return app.recorder.record()
        getPreferences(MODE_PRIVATE).edit().putBoolean(ASKED, true).apply()
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Composable
    private fun Screen() {
        val state by app.recorder.state.collectAsStateWithLifecycle()
        val drives by app.library.drives.collectAsStateWithLifecycle()
        val sharing by app.shares.state.collectAsStateWithLifecycle()
        // a sample that is not being recorded ends with Back; otherwise Back leaves the app as usual
        BackHandler(enabled = state.demo && !state.recording) { app.stopSample() }
        LiveScreen(app.recorder, app.engine, SystemClock::elapsedRealtime, drives, sharing, actions = this)
    }

    override fun press(action: MainAction) {
        when (action) {
            MainAction.SAMPLE -> app.startSample()
            MainAction.ALLOW -> app.boards.ask()
            MainAction.RECORD -> record()
            MainAction.MARK -> app.recorder.mark()
            MainAction.END_DRIVE -> app.recorder.stop()
            MainAction.WAIT -> Unit
        }
    }

    override fun stopRecording() = app.recorder.stop()

    override fun endSample() = app.stopSample()

    override fun share(drive: DriveInfo) {
        lifecycleScope.launch { app.shares.prepare(drive)?.let { startActivity(it) } }
    }

    private companion object { const val ASKED = "asked_for_notifications" }
}
