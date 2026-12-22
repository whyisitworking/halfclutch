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
