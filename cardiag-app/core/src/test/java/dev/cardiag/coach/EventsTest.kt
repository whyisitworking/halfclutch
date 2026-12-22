package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where one slowing, change of gear, pull-away or cruise ends and the next begins. */
class EventsTest {
    private val events = Events()
    private var t = 0L

    private fun at(kmh: Float, pedal: Float = 20f, clutch: Boolean = false, brake: Boolean = false, ms: Long = 100): Marks {
        t += ms
        events.add(cruise(t).copy(kmh = kmh, pedal = pedal, clutch = clutch, brake = brake))
        return events.marks
    }

    /** Lift, brake, clutch, stop: one slowing. Speeding up and lifting again: the next. */
    @Test fun aSlowingLastsUntilTheCarHasSpedUpAndSlowsAgain() {
        at(30f); at(40f)
        val lift = at(50f, pedal = 0f).slowing
        assertEquals(lift, at(45f, pedal = 0f).slowing)
        assertEquals(lift, at(40f, pedal = 0f, brake = true).slowing)
        assertEquals("touching the accelerator does not end it", lift, at(39f).slowing)
        assertEquals(lift, at(38f, pedal = 0f, brake = true).slowing)
        assertEquals(lift, at(10f, pedal = 0f, clutch = true).slowing)
        assertEquals("nor does speeding up, until it slows again", lift, at(20f).slowing)
        assertEquals(lift + 1, at(20f, pedal = 0f, brake = true).slowing)
    }

    @Test fun aChangeOfGearBeginsAsTheFootLiftsForIt() {
        val before = at(30f).shift
        val lift = at(30f, pedal = 0f).shift
        assertEquals(before + 1, lift)
        assertEquals("the clutch belongs to it", lift, at(30f, pedal = 0f, clutch = true, ms = 300).shift)
        assertEquals(lift, at(30f, ms = 800).shift)
        assertEquals("with the foot on the accelerator, the clutch begins one", lift + 1, at(35f, clutch = true, ms = 5_000).shift)
    }

    @Test fun pullAwaysAndCruises() {
        val stood = at(0f)
        assertEquals(stood.start + 1, at(5f).start)
        assertEquals(stood.start + 1, at(30f).start)
        val cruise = at(50f).cruise
        assertEquals(cruise, at(52f, pedal = 0f).cruise)
        assertEquals(cruise + 1, at(50f, brake = true).cruise)
        at(50f)
        assertEquals(cruise + 2, at(50f, clutch = true).cruise)
    }

    /** A new drive's events are never taken for the last one's. */
    @Test fun theNextDriveGoesOnCounting() {
        at(30f, pedal = 0f); at(0f); at(20f, brake = true)
        val last = events.marks
        val next = Events(last.next()).marks
        for (topic in listOf("slowing", "shift", "start", "cruise")) assertTrue(topic, next[topic]!! > last[topic]!!)
    }
}
