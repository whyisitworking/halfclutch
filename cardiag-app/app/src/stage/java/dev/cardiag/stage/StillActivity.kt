package dev.cardiag.stage

import android.app.PictureInPictureParams
import android.os.Bundle
import android.os.SystemClock
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.cardiag.app.CardiagApp
import dev.cardiag.board.SimBoard
import dev.cardiag.check.CheckSource
import dev.cardiag.check.CheckState
import dev.cardiag.check.EngineCheck
import dev.cardiag.check.Problem
import dev.cardiag.check.Sureness
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Dot
import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.coach.Said
import dev.cardiag.coach.Verdict
import dev.cardiag.live.Flag
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.recording.Link
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.RecorderState
import dev.cardiag.ui.CardiagScreen
import dev.cardiag.ui.LiveModel
import dev.cardiag.ui.PipScreen
import dev.cardiag.ui.Place
import dev.cardiag.ui.ScreenActions
import dev.cardiag.ui.Sharing
import dev.cardiag.ui.engine.CarViewChoice
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.words.Hearing
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.reflect.Proxy

/**
 * Holds the live screen, or with `--ez window true` the small window, in one state, for pictures: the engine runs from a
 * real drive, and the recorder, the coach and the check say what [still] makes up for the name in
 * `show`. `--es view EYES` opens the car in that view. Nothing is recorded, and no press does anything.
 */
class StillActivity : ComponentActivity() {
    private class Still(
        val recorder: RecorderState = RecorderState(Link.LISTENING), val coach: CoachState = CoachState(known = true),
        val check: CheckState = CheckState.Waiting,
        /** Follows the recorder saying it was recording just before. */
        val justSaved: Boolean = false, val stranger: Boolean = false, val engineOff: Boolean = false,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as CardiagApp
        val lines = app.pieceOfDrive(DRIVE)
        app.recorder.autoRecord(false)
        app.recorder.attach { SimBoard(lines, SystemClock::elapsedRealtime) }
        val still = still(intent.getStringExtra("show").orEmpty())
        val began = SystemClock.elapsedRealtime()
        val car = object : LiveSource by app.recorder {
            override val state = MutableStateFlow(still.recorder)
            override fun flags() = if (still.recorder.recording) listOf(Flag(began + MARKED_AFTER_MS)) else emptyList()
            override fun snapshot(): LiveSnapshot = app.recorder.snapshot().let {
                if (still.stranger) it.copy(known = false, engine = null, effort = null) else if (still.engineOff) it.copy(engine = 0f, effort = 0f) else it.copy(known = true)
            }
        }
        val coach = MutableStateFlow(still.coach)
        // one of each now and then, the last a mistake put right
        val dots = listOf(1 to Verdict.FINE, 5 to Verdict.BAD, 9 to Verdict.FINE, 14 to Verdict.GOOD, 17 to Verdict.FINE, 22 to Verdict.BEST, 26 to Verdict.GOOD)
            .map { (s, v) -> Dot(began + s * 1_000, v, news = s == 26) }
        val live = LiveModel(SystemClock::elapsedRealtime) { if (still.recorder.recording && still.coach.talks) dots.filter { SystemClock.elapsedRealtime() - it.tMs > 1_500 } else emptyList() }.apply {
            if (still.justSaved) follow(still.recorder.copy(recording = true, driveId = "1"), still.coach.copy(driving = true), still.check)
            follow(still.recorder, still.coach, still.check)
        }
        val check = object : CheckSource {
            override val check = MutableStateFlow(still.check)
            override val lastCheck = MutableStateFlow<EngineCheck?>(null)
        }
        val engine = EngineState(car, isConnected = { still.recorder.connected || SystemClock.elapsedRealtime() - began < RUNS_FIRST_MS }, view = CarViewChoice(intent.getStringExtra("view")))
        val actions = Proxy.newProxyInstance(classLoader, arrayOf(ScreenActions::class.java)) { self, method, args ->
            when (method.name) { "equals" -> self === args[0]; "hashCode" -> 0; else -> null }
        } as ScreenActions
        setContent {
            if (intent.getBooleanExtra("window", false)) PipScreen(car, coach, live, SystemClock::elapsedRealtime)
            else CardiagScreen(
                car, app.recorder, app.scanPress.wish, Hearing(), engine, SystemClock::elapsedRealtime, live, check, emptyList(), emptyList(), Sharing(),
                Place.Live, coach, app.lessons, app.reader.reading, actions,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (intent.getBooleanExtra("window", false)) enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
    }

    private fun still(show: String): Still {
        val now = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        val parked = RecorderState(Link.LISTENING)
        val drive = parked.copy(recording = true, sinceMs = now - 754_000, driveId = "1")
        val on = CoachState(CoachMode.FEEDBACK, setOf("throttle", "brakes", "fuel", "clutch", "gears", "warm-up"), known = true)
        fun said(act: String, why: String, agoMs: Long = 0, over: Boolean = false) = on.copy(
            driving = true, lastSaid = Said(Remark(0, 0, Reason.EARLY, "", act, why), now - agoMs, (now - agoMs).takeIf { over }),
        )
        fun done(vararg problems: Problem) = CheckState.Done(EngineCheck(wall - 20_000, problems.toList(), light = problems.any { it.sureness == Sureness.STORED }, complete = true))
        val egr = Problem("P0401", "Exhaust recirculation (EGR) is too low", Sureness.STORED)
        return when (show) {
            "ready" -> Still(parked)
            "engineoff" -> Still(parked, engineOff = true)
            "checking" -> Still(parked, check = CheckState.Checking)
            "none" -> Still(parked, on, done())
            "one" -> Still(parked, on, done(egr))
            "two" -> Still(parked, on, done(egr, egr.copy(code = "P1188", name = null)))
            "partly" -> Still(parked, on, CheckState.Done(EngineCheck(wall, listOf(egr), complete = false)))
            "hours" -> Still(drive.copy(sinceMs = now - 7_234_000), on, done())
            "possible" -> Still(parked, on, done(egr.copy(sureness = Sureness.PENDING)))
            "noanswer" -> Still(parked, on, CheckState.NoAnswer)
            "promise" -> Still(drive, on, done())
            "coach" -> Still(drive, said("Stay in 2nd longer.", "Too early for 3rd"))
            "polish" -> Still(drive, said("Stay in 2nd longer.", "Too early for 3rd").copy(mode = CoachMode.POLISH))
            "long" -> Still(drive, said("Take neutral.", "The clutch is still down").copy(focus = setOf("gears")))
            "gone" -> Still(drive, said("Stay in 2nd longer.", "Too early for 3rd", 10_000, over = true))
            "itself" -> Still(drive.copy(sinceMs = now, byItself = true), on, done())
            "await" -> Still(parked.copy(auto = true), on)
            "autohome" -> Still(parked.copy(auto = true), on, done())
            "unkept" -> Still(parked.copy(unrecordedSinceMs = now), on, done())
            "passive" -> Still(drive.copy(sinceMs = now), on.copy(mode = CoachMode.PASSIVE))
            "passivelater" -> Still(drive, on.copy(mode = CoachMode.PASSIVE))
            "notes" -> Still(parked.copy(savedMs = 1_380_000), on.copy(mode = CoachMode.PASSIVE), done(), justSaved = true, engineOff = true)
            "saved" -> Still(parked.copy(savedMs = 1_380_000), on, done(), justSaved = true, engineOff = true)
            "silent" -> Still(parked.copy(link = Link.SILENT), engineOff = true)
            "cable" -> Still(drive.copy(link = Link.NONE, paused = true), on)
            "permission" -> Still(RecorderState(Link.NEEDS_PERMISSION))
            "storage" -> Still(parked.copy(storageFailed = true))
            "fault" -> Still(parked.copy(appFault = true))
            "low" -> Still(drive.copy(storageLow = true))
            "old" -> Still(RecorderState(Link.TOO_OLD))
            "strangeboard" -> Still(RecorderState(Link.NOT_OUR_BOARD))
            "connecting" -> Still(RecorderState(Link.CONNECTING))
            "first" -> Still(RecorderState())
            "stranger" -> Still(parked, stranger = true)
            "example" -> Still(parked.copy(demo = true))
            else -> error("nothing is called \"$show\" here")
        }
    }

    private companion object {
        const val MARKED_AFTER_MS = 6_000L
        /** A cable that comes out does so after the line has been drawn. */
        const val RUNS_FIRST_MS = 6_000L
    }
}
