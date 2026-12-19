package dev.cardiag.stage

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import dev.cardiag.app.CardiagApp
import dev.cardiag.app.MainActivity
import dev.cardiag.board.SimBoard
import dev.cardiag.board.readCanlog
import dev.cardiag.live.DemoDrive
import dev.cardiag.ui.CardiagTheme
import dev.cardiag.ui.LiveScreen
import dev.cardiag.live.RecorderStrip
import dev.cardiag.ui.engine.EngineCanvas
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.live.Flag
import dev.cardiag.live.LineHistory
import dev.cardiag.ui.engine.RecorderCanvas
import dev.cardiag.ui.engine.RunEngine
import dev.cardiag.ui.paperBackground
import java.util.zip.GZIPInputStream

/** `am start -n dev.cardiag/dev.cardiag.stage.StageActivity --ef t 40 --ez recorder true --ez run true` */
class StageActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("listen", false)) {
            val lines = GZIPInputStream(assets.open("demo.canlog")).use { readCanlog(it) }.map {
                // the recorded traffic with the engine turned over: 1,500 rpm in message 316
                if (it.text.startsWith("t316")) it.copy(text = it.text.take(9) + "7017" + it.text.drop(13)) else it
            }
            (application as CardiagApp).recorder.attach { SimBoard(lines, SystemClock::elapsedRealtime, speed = intent.getFloatExtra("speed", 1f)) }
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }
        if (intent.getBooleanExtra("bench", false)) {
            // the whole live screen with full data, fed twice as fast as the car, screen kept on
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val recorder = (application as CardiagApp).recorder
            val lines = GZIPInputStream(assets.open("demo.canlog")).use { readCanlog(it) }
            if (savedInstanceState == null) recorder.attach(demo = true) { SimBoard(lines, SystemClock::elapsedRealtime, speed = 2f) }
            setContent {
                CardiagTheme {
                    val engine = remember { EngineState(recorder::snapshot, SystemClock::elapsedRealtime) }
                    RunEngine(engine)
                    LiveScreen(recorder, engine, SystemClock::elapsedRealtime, onRecord = recorder::record, onMark = recorder::mark, onStop = recorder::stop)
                }
            }
            return
        }
        val start = intent.getFloatExtra("t", 40f)
        val recorder = intent.getBooleanExtra("recorder", false)
        val run = intent.getBooleanExtra("run", false)
        val demo = DemoDrive()
        val history = LineHistory()
        val strip = RecorderStrip(PERIODS.keys.toList())
        for (ms in 0..(start * 1000).toLong() step 20) demo.at(ms / 1000f).let { history.add(ms, it.engineRpm!!, it.load) }
        for ((id, period) in PERIODS) for (ms in 0..(start * 1000).toLong() step period) strip.onFrame(id, (ms / period % 24).toInt(), ms)
        val opened = SystemClock.elapsedRealtime()
        val now = { (start * 1000).toLong() + if (run) SystemClock.elapsedRealtime() - opened else 0L }
        val flags = listOf(Flag(38_600, "Felt off", true), Flag(30_000, "Fully warm", false))
        setContent {
            CardiagTheme {
                val state = remember {
                    EngineState({ demo.at(now() / 1000f) }, now).apply { repeat(240) { advance(.016f) } }
                }
                if (run) RunEngine(state)
                Box(Modifier.fillMaxSize().paperBackground().statusBarsPadding()) {
                    val shape = Modifier.fillMaxWidth().aspectRatio(390f / 500f)
                    if (recorder) RecorderCanvas(state, strip, history, { flags }, shape) else EngineCanvas(state, history, { flags }, shape)
                }
            }
        }
    }

    private companion object {
        val PERIODS = linkedMapOf(
            0x0A0 to 10L, 0x0A1 to 10L, 0x18F to 10L, 0x260 to 10L, 0x2A0 to 10L, 0x2C0 to 10L, 0x316 to 10L, 0x329 to 10L,
            0x545 to 10L, 0x350 to 20L, 0x4F0 to 20L, 0x580 to 20L, 0x5E4 to 100L, 0x690 to 100L, 0x5A0 to 1000L, 0x5A1 to 1005L, 0x5A2 to 1000L,
        )
    }
}
