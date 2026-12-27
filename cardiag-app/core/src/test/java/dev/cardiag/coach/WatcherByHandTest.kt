package dev.cardiag.coach

import dev.cardiag.live.CarMoment
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Drives made by hand, for what the sample drives hold none of: the small corrections must keep out of it (D79). */
class WatcherByHandTest {
    private val trees = Trees.load()
    private val said = ArrayList<Remark>()
    private val watcher = Watcher(trees) { said.add(it) }
    private var ms = 0L
    private var kmh = 0f
    private var rpm = 780f

    /** For [seconds] from where the car is to [to] km/h. In [gear], the wheels turn the engine; without one it goes to [revs]. */
    private fun drive(seconds: Double, to: Float = kmh, gear: Int = 0, pedal: Float = 0f, brake: Boolean = false, clutch: Boolean = gear == 0, revs: Float = 780f, coolant: Float = 85f, watcher: Watcher = this.watcher) {
        val n = (seconds * 50).toInt()
        val from = kmh
        for (k in 1..n) {
            ms += 20
            kmh = from + (to - from) * k / n
            rpm = if (gear > 0) (Ticks.perKmh(gear)!! * kmh).toFloat() else rpm + (revs - rpm) * .08f
            watcher.motion(ms, 0f, 0f, 9.81f, 0f, 0f, 0f)
            watcher.heard(ms, true, CarMoment(ms, rpm, kmh, .3f, pedal, coolant, clutch, brake))
        }
    }

    private fun upTo(speed: Float) {
        drive(4.0)
        drive(3.0, 15f, gear = 1, pedal = 18f)
        drive(.8, revs = 1_100f)
        drive(5.0, 33f, gear = 2, pedal = 20f)
        drive(.8, revs = 1_300f)
        drive(8.0, speed, gear = 3, pedal = 20f)
        drive(6.0, speed, gear = 3, pedal = 12f)
    }

    private fun hints() = said.filter { it.reason.hint }

    @Test fun `nothing small in an emergency stop`() {
        for (both in listOf(false, true)) for (speed in listOf(50f, 60f, 80f)) {
            upTo(speed)
            said.clear()
            // harder and harder, as such a stop begins
            drive(.6, speed - 3, gear = if (both) 0 else 3, brake = true)
            drive(speed / 25.0, 0f, gear = 0, brake = true)
            drive(12.0, 0f, brake = true)
            assertTrue("$speed: $said", said.any { it.reason == Reason.HARDSTOP })
            assertTrue("$speed, both pedals $both: $said", said.all { it.reason == Reason.HARDSTOP })
        }
    }

    @Test fun `a braking is spoken of once it is over`() {
        upTo(50f)
        said.clear()
        drive(4.0, 18f, gear = 3, brake = true)
        assertTrue("still braking: $said", said.isEmpty())
        drive(4.0, 18f, gear = 2, pedal = 6f)
        assertTrue("$said", said.any { it.reason == Reason.SOFTBRAKE })
    }

    @Test fun `creeping off at idle is no mistake`() {
        repeat(6) {
            drive(4.0)
            drive(4.0, 6f, gear = 0, clutch = false, revs = 775f)
            drive(3.0, 0f, brake = true)
        }
        assertFalse("${hints()}", hints().any { it.reason == Reason.LITTLEREVS })
    }

    @Test fun `no foot is free for the accelerator while braking`() {
        upTo(45f)
        said.clear()
        drive(2.5, 26f, gear = 3, brake = true)
        drive(1.0, 23f, brake = true, revs = 900f)
        drive(.3, 22f, gear = 2, brake = true)
        drive(4.0, 28f, gear = 2, pedal = 15f)
        assertFalse("$said", said.any { it.reason == Reason.MOREREVS })
    }

    @Test fun `another gear is asked for as soon as the last was taken`() {
        upTo(45f)
        said.clear()
        drive(8.0, 25f, gear = 3, pedal = 6f)
        assertTrue("$said", said.any { it.reason == Reason.LOWER })
        val first = said.last { it.reason == Reason.LOWER }.tMs
        drive(.8, 24f, revs = 1_600f)
        drive(3.0, 33f, gear = 2, pedal = 22f)
        drive(.8, 32f, revs = 1_250f)
        drive(5.0, 24f, gear = 3, pedal = 6f)
        val again = said.filter { it.reason == Reason.LOWER && it.tMs > first }
        assertTrue("$said", again.isNotEmpty() && again.none { it.why.startsWith("Still") })
    }

    @Test fun `even changes up are not corrected`() {
        for (pull in listOf(2.0, 3.0, 5.0)) for (clutch in listOf(.4, .6, .8)) {
            drive(4.0)
            drive(pull, 18f, gear = 1, pedal = 22f)
            rpm = 1_224f
            drive(clutch, 18f, revs = 1_224f)
            drive(5.0, 33f, gear = 2, pedal = 20f)
            drive(2.0, 33f, gear = 2, pedal = 8f)
            drive(6.0, 0f, brake = true)
        }
        assertTrue("${hints()}", hints().none { it.reason in setOf(Reason.QUICKER, Reason.LETDROP) })
    }

    @Test fun `steady speed is not praised once it is over`() {
        upTo(50f)
        drive(16.0, 50f, gear = 3, pedal = 12f)
        said.clear()
        drive(8.0, 25f, gear = 3)
        assertFalse("$said", said.any { it.reason == Reason.STEADY })
    }

    @Test fun `revs that dip on moving off are`() {
        repeat(4) {
            drive(6.0)
            rpm = 590f
            drive(.4, 2f, clutch = true, revs = 580f)
            drive(3.0, 12f, gear = 0, clutch = false, pedal = 5f, revs = 900f)
            drive(4.0, 0f, brake = true)
        }
        assertTrue("$said", said.any { it.reason == Reason.LITTLEREVS })
    }

    /** The revs as the clutch comes up, against what the gear needs. */
    private fun change(from: Int, to: Int, speed: Float, times: Float) {
        drive(4.0)
        drive(3.0, 12f, gear = 1, pedal = 18f)
        drive(6.0, speed, gear = from, pedal = 14f)
        drive(1.2, speed, revs = rpm)
        rpm = (Ticks.perKmh(to)!! * speed).toFloat() * times
        ms += 20; watcher.heard(ms, true, CarMoment(ms, rpm, kmh, .3f, 0f, 85f, true, false))
        drive(.2, speed, revs = rpm)
        drive(5.0, speed, gear = to, pedal = 12f)
        drive(5.0, 0f, brake = true)
    }

    @Test fun `revs that do not fit the new gear are`() {
        for ((reason, test) in listOf(
            Reason.QUICKER to { change(2, 3, 36f, .7f) }, Reason.LETDROP to { change(2, 3, 36f, 1.35f) }, Reason.MOREREVS to { change(3, 2, 26f, .75f) },
        )) {
            said.clear()
            repeat(3) { test() }
            assertTrue("$reason: $said", said.any { it.reason == reason })
        }
    }

    /** A reason takes long, but the question after an emergency stop waits for its end (D80). */
    @Test fun `a reason does not swallow the question after an emergency stop`() {
        val said = ArrayList<Remark>()
        val watcher = Watcher(trees, speaks = { it == Reason.COLD || it == Reason.HARDSTOP }, explains = { true }) { said.add(it) }
        fun cold(seconds: Double, to: Float = kmh, gear: Int = 0, pedal: Float = 0f, brake: Boolean = false, clutch: Boolean = gear == 0) =
            drive(seconds, to, gear, pedal, brake, clutch, coolant = 30f, watcher = watcher)
        cold(4.0)
        cold(2.0, 12f, gear = 1, pedal = 18f)
        cold(.8)
        while (said.isEmpty() && kmh < 70) cold(.2, kmh + 2, gear = 2, pedal = 20f)
        val first = said.single()
        assertTrue("$first", first.reason == Reason.COLD && first.text.endsWith(Reason.COLD.because!!))
        cold(kmh / 26.0, 0f, brake = true)
        cold(12.0, 0f, brake = true)
        val asked = said.first { it.reason == Reason.HARDSTOP }
        assertTrue("after the reason: $said", asked.tMs >= first.tMs + first.saysMs)
        assertTrue("later than it otherwise may be, or this shows nothing: $asked", asked.tMs - asked.momentMs > 6_000)
    }
}
