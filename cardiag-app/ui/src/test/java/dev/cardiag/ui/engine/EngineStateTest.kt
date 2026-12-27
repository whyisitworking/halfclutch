package dev.cardiag.ui.engine

import dev.cardiag.live.Flag
import dev.cardiag.live.Instruments
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineStateTest {
    private var connected = true
    private val engine = EngineState(car { LiveSnapshot(true, 1, 1, 0, engine = 2_000f, speed = 50f, effort = .8f, coolant = 90f) }, { connected })
    private fun run(fromMs: Long, toMs: Long) { for (t in fromMs..toMs step 16) engine.advance(.016f, t) }

    /** The paper stops where it was, as on the website, instead of rolling halfway off and freezing there. */
    @Test fun thePaperStopsWithTheConnection() {
        run(1_000, 3_000)
        val stoppedAt = engine.timeMs
        connected = false
        run(3_016, 9_000)
        assertEquals(stoppedAt, engine.timeMs)
        assertTrue(engine.resting)
    }

    @Test fun thePaperMovesOnWithTheNextConnection() {
        run(1_000, 3_000); connected = false; run(3_016, 4_000); connected = true
        engine.advance(.016f, 9_000)
        assertEquals(9_000, engine.timeMs)
    }

    private var moment = 0L
    private val past = EngineState(car { LiveSnapshot(true, 0, 0, 0, engine = 2_000f, speed = 50f, effort = .8f, coolant = 90f) }, momentAt = { moment })

    /** Paused, a past drive stands still and costs nothing, once its colours have settled. */
    @Test fun aPausedDriveStandsStill() {
        for (t in 0..3_000L step 16) { moment = t; past.advance(.016f, t) }
        val crank = past.crank
        for (t in 3_000..12_000L step 16) past.advance(.016f, t)
        assertEquals(crank, past.crank, 0.0)
        assertEquals(0f, past.shakeX, 0f)
        assertTrue(past.resting)
        val frame = past.frame
        past.advance(.016f, 12_016)
        assertEquals("nothing is drawn again", frame, past.frame)
        moment = 60_000
        past.advance(.016f, 12_032)
        assertEquals("until another moment is chosen", 60_000, past.momentMs)
        assertEquals(false, past.resting)
    }

    /** What arrives last must still be drawn, though nothing else moves. */
    @Test fun itDoesNotRestWhileTheDriveIsStillBeingRead() {
        var waiting = true
        val unread = EngineState(car { LiveSnapshot.Empty }, momentAt = { 5_000 }, isWaiting = { waiting })
        for (t in 0..6_000L step 16) unread.advance(.016f, t)
        assertEquals(false, unread.resting)
        waiting = false
        val frame = unread.frame
        unread.advance(.016f, 6_016)
        assertEquals(frame + 1, unread.frame)
        unread.advance(.016f, 6_032)
        assertTrue(unread.resting)
    }

    /** The live engine fades in with the connection, and out again without it. */
    @Test fun itComesAndGoesWithTheConnection() {
        assertEquals(0f, engine.alive, 0f)
        run(1_000, 1_200); assertTrue(engine.alive in .001f.. .9f)
        run(1_216, 6_000); assertEquals(1f, engine.alive, 0f)
        connected = false
        run(6_016, 12_000); assertEquals(0f, engine.alive, 0f)
    }

    /** The car moves with the engine that drives it, and rests with it. */
    @Test fun theCarMovesWithItsEngine() {
        run(1_000, 2_000)
        assertEquals("one crankshaft for both drawings", engine.crank, engine.pose.crank, 0.0)
        assertEquals("63 frames at 50 km/h", 63 * .016 * 50 / 3.6, engine.pose.road, .001)
        assertTrue(engine.pose.running)
        val (crank, road) = engine.crank to engine.pose.road
        engine.advance(.016f, 2_016, still = true)
        assertEquals("with animations off neither turns", crank to road, engine.crank to engine.pose.road)
        connected = false
        run(2_032, 8_000)
        val stopped = engine.pose.road
        run(8_016, 9_000)
        assertEquals("and it rests with it", stopped, engine.pose.road, 0.0)
        assertTrue(engine.resting)
    }

    /** Dragged slowly, in steps shorter than a jump, it still shows only what is known where the finger is. */
    @Test fun aSlowDragCarriesNothingOver() {
        var at = 0L
        val drive = EngineState(car { LiveSnapshot(true, 0, 0, 0, engine = 2_000f, speed = 50f, effort = .8f, coolant = 90f, clutch = false, brake = at > 2_000, gear = if (at > 2_000) null else 4) }, momentAt = { at })
        for (t in 0..2_000L step 16) { at = t; drive.advance(.016f, t) }
        assertEquals(4 to 0f, drive.pose.gear to drive.pose.brake)
        at = 2_400
        drive.advance(0f, 2_016, placed = true)
        assertEquals(null to 1f, drive.pose.gear to drive.pose.brake)
    }

    /** Up to half a second is the drive going on, more is another moment. */
    @Test fun halfASecondIsAJump() {
        fun gearAfter(ms: Long): Int? {
            var at = 0L
            val drive = EngineState(car { LiveSnapshot(true, 0, 0, 0, engine = 2_000f, speed = 50f, effort = .8f, coolant = 90f, clutch = false, gear = if (at > 1_000) null else 4) }, momentAt = { at })
            for (t in 0..1_000L step 10) { at = t; drive.advance(.01f, t) }
            at += ms
            drive.advance(.01f, at)
            return drive.pose.gear
        }
        assertEquals(4 to null, gearAfter(500) to gearAfter(501))
    }

    /** Dragged along a past drive, its pedals and gear are at once those of the moment under the finger. */
    @Test fun anotherMomentOfAPastDriveIsShownAtOnce() {
        var at = 0L
        val drive = EngineState(car { LiveSnapshot(true, 0, 0, 0, engine = 2_000f, speed = 50f, effort = .8f, coolant = 90f, clutch = at > 10_000, gear = if (at > 10_000) null else 3) }, momentAt = { at })
        for (t in 0..2_000L step 16) { at = t; drive.advance(.016f, t) }
        assertEquals(3 to 0f, drive.pose.gear to drive.pose.clutch)
        at = 20_000
        drive.advance(.016f, 2_016)
        assertEquals(null to 1f, drive.pose.gear to drive.pose.clutch)
        val road = drive.pose.road
        for (t in 2_032..6_000L step 16) drive.advance(.016f, t)
        assertTrue("and then it stands", drive.resting)
        assertEquals(road, drive.pose.road, 0.0)
    }

    /** A pedal on its way arrives, though the drive has just been paused. */
    @Test fun aPausedPedalStillArrives() {
        var clutch = false
        var at = 0L
        val drive = EngineState(car { LiveSnapshot(true, 0, 0, 0, engine = 0f, speed = 0f, effort = 0f, coolant = 90f, clutch = clutch) }, momentAt = { at })
        for (t in 0..5_000L step 16) { at = t; drive.advance(.016f, t) }
        clutch = true
        for (t in 5_016..8_000L step 16) drive.advance(.016f, t)
        assertEquals(1f, drive.pose.clutch, 0f)
        assertTrue(drive.resting)
    }

    @Test(expected = IllegalArgumentException::class) fun anEngineTheDrawingHasNoRoomForIsRefused() { EngineState(car(listOf(1, 2, 3)) { LiveSnapshot.Empty }) }
}

/** A car that is only drawn: all the engine reads of it. */
private fun car(firingOrder: List<Int> = listOf(1, 3, 4, 2), now: () -> LiveSnapshot) = object : Instruments {
    override val redLineRpm = 4_500f
    override val firingOrder = firingOrder
    override val history: LineHistory get() = error("the engine does not read the paper")
    override fun snapshot() = now()
    override fun flags() = emptyList<Flag>()
}
