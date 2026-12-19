package dev.cardiag.ui.engine

import dev.cardiag.live.LiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineStateTest {
    private var connected = true
    private val engine = EngineState({ LiveSnapshot(1, 1, 1, 0, engine = 2_000f, speed = 50f, effort = .8f, coolant = 90f) }, { connected })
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
}
