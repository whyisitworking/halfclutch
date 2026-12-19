package dev.cardiag.app

import dev.cardiag.recording.Link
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.drive.DriveInfo
import dev.cardiag.ui.CardiagTheme
import dev.cardiag.ui.DrivesScreen
import dev.cardiag.ui.HomeAction
import dev.cardiag.ui.HomeScreen
import dev.cardiag.ui.LiveScreen
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RunEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val app get() = application as CardiagApp

    // Whatever the answer, the drive is recorded; without it there is just no notification.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { app.recorder.record() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { CardiagTheme { Screens() } }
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
    private fun Screens() {
        val recorder = app.recorder
        val state by recorder.state.collectAsStateWithLifecycle()
        val engine = remember { EngineState(recorder::snapshot, SystemClock::elapsedRealtime) }
        var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
        engine.paperMoves = screen == Screen.LIVE
        if (screen != Screen.DRIVES) RunEngine(engine)
        val drives by produceState(emptyList<DriveInfo>(), state.drives, state.driveId) {
            value = withContext(Dispatchers.IO) { app.store.list().filter { it.id != state.driveId } }
        }
        // plugging in opens the live screen; losing the board leads home, where the next step is explained
        val connected = state.link == Link.LISTENING || state.link == Link.SILENT
        var wasConnected by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(connected) {
            if (connected && !wasConnected) screen = Screen.LIVE
            if (!connected && screen == Screen.LIVE) screen = Screen.HOME
            wasConnected = connected
        }
        BackHandler(enabled = screen != Screen.HOME) {
            // a demo that is not being recorded ends when its screen is left
            if (screen == Screen.LIVE && state.demo && !state.recording) app.stopDemo()
            screen = Screen.HOME
        }
        AnimatedContent(screen, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "screen") {
            when (it) {
                Screen.HOME -> HomeScreen(recorder, engine, drives, onAction = { action ->
                    when (action) {
                        HomeAction.DEMO -> app.startDemo()
                        HomeAction.LIVE -> screen = Screen.LIVE
                        HomeAction.END_DRIVE -> recorder.stop()
                        HomeAction.ALLOW -> app.boards.ask()
                    }
                }, onDrives = { screen = Screen.DRIVES })
                Screen.LIVE -> LiveScreen(recorder, engine, SystemClock::elapsedRealtime, onRecord = ::record, onMark = recorder::mark, onStop = recorder::stop)
                Screen.DRIVES -> DrivesScreen(drives) { screen = Screen.HOME }
            }
        }
    }

    private enum class Screen { HOME, LIVE, DRIVES }

    private companion object { const val ASKED = "asked_for_notifications" }
}
