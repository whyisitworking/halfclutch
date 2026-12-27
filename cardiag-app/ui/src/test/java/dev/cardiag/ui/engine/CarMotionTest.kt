package dev.cardiag.ui.engine

import dev.cardiag.live.LiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarMotionTest {
    private val motion = CarMotion()
    private val pose get() = motion.pose
    private fun car(kmh: Float = 50f, pedal: Float? = 0f, clutch: Boolean? = false, brake: Boolean? = false, gear: Int? = 3, effort: Float = .3f, rpm: Float? = 2_000f) =
        LiveSnapshot(true, 1, 1, 0, engine = rpm, speed = kmh, effort = effort, coolant = 90f, pedal = pedal, clutch = clutch, brake = brake, gear = gear)
    private fun run(seconds: Double, s: LiveSnapshot, moves: Boolean = true) = repeat((seconds * 100).toInt()) { motion.step(.01f, s, moves = moves) }

    @Test fun theRoadGoesAsFastAsTheCar() {
        run(1.0, car(kmh = 36f)); assertEquals("ten metres a second at 36 km/h", 10.0, pose.road, .001)
        assertEquals("the wheels roll on it", 10 / .3, pose.wheel, .001)
        run(1.0, car(kmh = 72f)); assertEquals("twice as fast at 72", 30.0, pose.road, .001)
        run(1.0, car(kmh = 0f)); assertEquals("standing, nothing", 30.0, pose.road, .001)
        run(1.0, car(kmh = 72f), moves = false); assertEquals("nor while the drive is paused", 30.0, pose.road, .001)
    }

    @Test fun aGearIsHeldThroughAFlicker() {
        run(.5, car(gear = 3)); assertEquals(3, pose.gear)
        run(.9, car(gear = null)); assertEquals("between two readings", 3, pose.gear)
        run(.1, car(gear = 3)); run(.9, car(gear = null)); assertEquals("counted anew", 3, pose.gear)
        run(.2, car(gear = null)); assertNull("not told for a second: not known", pose.gear)
        run(.1, car(gear = 3)); run(.01, car(gear = null, clutch = true)); assertNull("with the clutch down at once", pose.gear)
    }

    @Test fun thePedalsAreEasedAndArrive() {
        run(.05, car(pedal = 1f, clutch = true, brake = true, gear = null))
        for (v in listOf(pose.pedal, pose.clutch, pose.brake)) assertTrue("$v", v in .3f.. .7f)
        assertEquals(false, motion.settled)
        run(2.0, car(pedal = 1f, clutch = true, brake = true, gear = null))
        assertEquals(listOf(1f, 1f, 1f), listOf(pose.pedal, pose.clutch, pose.brake))
        assertTrue(motion.settled)
    }

    @Test fun theLeverGoesWhereTheGearIs() {
        run(3.0, car(gear = 2)); assertEquals(-1f to -1f, pose.leverX to pose.leverY)
        run(3.0, car(gear = 3)); assertEquals(0f to 1f, pose.leverX to pose.leverY)
        run(3.0, car(gear = null, clutch = true)); assertEquals("not known: through the middle", 0f to 0f, pose.leverX to pose.leverY)
    }

    @Test fun whatIsNotKnownIsNotPressed() {
        motion.step(.01f, LiveSnapshot.Empty, jumped = true)
        assertEquals(listOf(0f, 0f, 0f), listOf(pose.pedal, pose.clutch, pose.brake))
        assertNull("no red line", pose.load)
        assertNull(pose.gear)
        assertEquals(false, pose.running)
    }

    @Test fun theRedLineGrowsWithTheEnginesWork() {
        fun load(effort: Float) = motion.run { step(.01f, car(effort = effort)); pose.load }
        assertEquals(listOf(0f, 0f, .5f, 1f, 1f), listOf(.05f, .1f, .45f, .8f, 1f).map(::load))
    }

    @Test fun aJumpCarriesNothingOver() {
        run(3.0, car(gear = 2))
        motion.step(.01f, car(pedal = .4f, clutch = false, brake = true, gear = 4), jumped = true)
        assertEquals(listOf(.4f, 0f, 1f, 0f, -1f), pose.run { listOf(pedal, clutch, brake, leverX, leverY) })
        motion.step(.01f, car(gear = null), jumped = true)
        assertNull("nor is the gear held", pose.gear)
    }

    @Test fun withAnimationsOffNothingTurns() {
        motion.step(.5f, car(pedal = .4f, clutch = true, gear = null), still = true)
        assertEquals(.4f to 1f, pose.pedal to pose.clutch)
        assertEquals(.0 to .0, pose.road to pose.wheel)
    }
}
