package dev.cardiag.stage

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import dev.cardiag.app.CardiagApp
import dev.cardiag.app.MainActivity
import dev.cardiag.board.BoardPort
import dev.cardiag.board.SimBoard
import dev.cardiag.board.SimEngine
import dev.cardiag.board.TimedLine
import dev.cardiag.car.CarProfile

/**
 * Opens the real app on a pretend adapter, for screenshots and timing. Options:
 * `--ez stranger true` pretends to be another car; `--ef speed 2` plays the messages faster; `--el from 10000 --el to 10050` repeats one moment;
 * `--ez answers true` pretends to be a board that can ask (V1015) on a parked car whose engine and one more module answer
 * a scan (with `stranger`, the Scan screen's two questions come first). Its engine keeps no problems, or with
 * `--es problems P0401,P1188` those, stored; with `--ez noAnswer true` it says nothing about them. Either means `answers`.
 * `--el unplug 20000` pulls the cable out after 20 s, and `--el replug 40000` pushes it back in after 40 s;
 * `--es show coach` holds the live screen in one state instead, by a name from [StillActivity].
 * `--ez sayTest true` only has the coach's voice say one phrase.
 */
class StageActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("sayTest", false)) {
            val app = application as CardiagApp
            val asked = SystemClock.elapsedRealtime()
            app.voice.say("Bit early for 3rd. Hold 2nd a little longer.") { ok -> Log.i("sayTest", "ok=$ok after ${SystemClock.elapsedRealtime() - asked} ms") }
            finish()
            return
        }
        if (intent.hasExtra("show")) {
            startActivity(Intent(this, StillActivity::class.java).putExtras(intent))
            finish()
            return
        }
        val speed = intent.getFloatExtra("speed", 1f)
        val from = intent.getLongExtra("from", 0)
        val to = intent.getLongExtra("to", Long.MAX_VALUE)
        val recorder = (application as CardiagApp).recorder
        val plug = { recorder.attach {
            val lines = (application as CardiagApp).pieceOfDrive(DRIVE)
            val stranger = intent.getBooleanExtra("stranger", false)
            val played = lines.filter { it.tMs in from until to }.map { TimedLine(it.tMs - from, if (stranger) it.text.replace("t2C0", "t17C") else it.text) }
            val problems = intent.getStringExtra("problems")
            val noAnswer = intent.getBooleanExtra("noAnswer", false)
            if (intent.getBooleanExtra("answers", false) || problems != null || noAnswer) {
                val about = SimEngine(problems?.split(',').orEmpty().map { it.trim() }.filter { it.isNotEmpty() }, silent = noAnswer)
                val profile = CarProfile.verna()
                val engine = checkNotNull(profile.engineRequestId)
                val speedLine = "t%03X8".format(checkNotNull(profile.roadSpeed).id)
                // the road speed's byte, as verna.json reads it; the clip is a drive, a scan needs the car to stand still
                val stopped = played.map { l -> if (!l.text.startsWith(speedLine)) l else TimedLine(l.tMs, l.text.replaceRange(5 + 2 * 6, 5 + 2 * 7, "00")) }
                val board = SimBoard(stopped, SystemClock::elapsedRealtime, speed, version = "V1015", car = PretendCar(engine, engine - 0x10, about))
                object : BoardPort by board { override val pretend = true }
            } else {
                SimBoard(played, SystemClock::elapsedRealtime, speed)
            }
        } }
        plug()
        val later = Handler(Looper.getMainLooper())
        intent.getLongExtra("unplug", 0).takeIf { it > 0 }?.let { later.postDelayed(recorder::detach, it) }
        intent.getLongExtra("replug", 0).takeIf { it > 0 }?.let { later.postDelayed(plug, it) }
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

/** 77 seconds of a real drive, gzipped, cut where it ends as it begins (samples/README.md). */
internal const val DRIVE = "drive.canlog"
