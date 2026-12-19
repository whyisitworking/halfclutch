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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.ui.CardiagTheme
import dev.cardiag.ui.LiveScreen
import dev.cardiag.ui.MainAction
import dev.cardiag.ui.PastDrive
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.ui.engine.RunEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val app get() = application as CardiagApp

    // Whatever the answer, the drive is recorded; without it there is just no notification.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { app.recorder.record() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        askForTheFastestRefresh()
        setContent { Screen() }
    }

    /** Phones often run apps below what their screen can do. The user wants the engine at 120 Hz. */
    private fun askForTheFastestRefresh() {
        val now = ContextCompat.getDisplayOrDefault(this).mode
        val same = ContextCompat.getDisplayOrDefault(this).supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
        same.maxByOrNull { it.refreshRate }?.let { best -> window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId } }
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
        val recorder = app.recorder
        val state by recorder.state.collectAsStateWithLifecycle()
        val engine = remember { EngineState(recorder::snapshot, SystemClock::elapsedRealtime) }
        engine.connected = state.link == Link.LISTENING || state.link == Link.SILENT
        RunEngine(engine)
        // the drawing wakes smoothly; the words follow in twenty steps, not with every frame
        val alive by remember { derivedStateOf { (engine.alive * 20).roundToInt() / 20f } }
        val drives by produceState(emptyList<PastDrive>(), state.drives, state.driveId) {
            val infos = withContext(Dispatchers.IO) { app.store.list().filter { it.id != state.driveId } }
            val known = value.associate { it.info.id to it.shape }
            value = infos.map { PastDrive(it, known[it.id]) }
            for (info in infos) if (known[info.id] == null) {
                val shape = withContext(Dispatchers.IO) { app.shapes.of(info) }
                value = value.map { if (it.info.id == info.id) PastDrive(info, shape) else it }
            }
        }
        // a sample that is not being recorded ends with Back; otherwise Back leaves the app as usual
        BackHandler(enabled = state.demo && !state.recording) { app.stopSample() }
        CardiagTheme(alive = alive) {
            LiveScreen(recorder, engine, SystemClock::elapsedRealtime, drives, onAction = ::act, onStop = recorder::stop, onEndSample = app::stopSample)
        }
    }

    private fun act(action: MainAction) = when (action) {
        MainAction.SAMPLE -> app.startSample()
        MainAction.ALLOW -> app.boards.ask()
        MainAction.RECORD -> record()
        MainAction.MARK -> app.recorder.mark()
        MainAction.END_DRIVE -> app.recorder.stop()
    }

    private companion object { const val ASKED = "asked_for_notifications" }
}
