package dev.cardiag.stage

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import dev.cardiag.app.CardiagApp
import dev.cardiag.app.MainActivity
import dev.cardiag.board.SimBoard
import dev.cardiag.board.TimedLine

/**
 * Opens the real app on a pretend adapter, for screenshots and timing. Options:
 * `--ez stranger true` pretends to be another car; `--ef speed 2` plays the messages faster; `--el from 10000 --el to 10050` repeats one moment.
 * `--ez sayTest true` only has the coach's voice say one phrase.
 */
class StageActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("sayTest", false)) {
            val app = application as CardiagApp
            val asked = SystemClock.elapsedRealtime()
            app.voice.say("Next long stop, try neutral.") { ok -> Log.i("sayTest", "ok=$ok after ${SystemClock.elapsedRealtime() - asked} ms") }
            finish()
            return
        }
        val speed = intent.getFloatExtra("speed", 1f)
        val from = intent.getLongExtra("from", 0)
        val to = intent.getLongExtra("to", Long.MAX_VALUE)
        (application as CardiagApp).recorder.attach {
            val lines = (application as CardiagApp).sampleDrive()
            val stranger = intent.getBooleanExtra("stranger", false)
            SimBoard(lines.filter { it.tMs in from until to }.map { TimedLine(it.tMs - from, if (stranger) it.text.replace("t2C0", "t17C") else it.text) }, SystemClock::elapsedRealtime, speed)
        }
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
