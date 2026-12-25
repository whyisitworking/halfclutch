package dev.cardiag.ui

import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.live.LiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sentence of a past drive at each moment: the coach's, as it would have been said, or the engine's own. */
class ReplayWordsTest {
    private val running = LiveSnapshot(true, 0, 17, 0, 780f, 0f, .12f, 88f)
    private val nothing = LiveSnapshot(true, 0, 17, 0, null, null, null, null)
    private fun remark(atS: Int, momentS: Int, text: String) = Remark(atS * 1_000L, momentS * 1_000L, Reason.entries.first(), text)
    private val said = listOf(remark(10, 8, "one"), remark(30, 27, "two"))

    private fun at(s: Int, from: Int = 0, on: Boolean = true, said: List<Remark>? = this.said, held: Boolean = false, car: LiveSnapshot = running, waiting: Boolean = false) =
        replayWords("23 Dec", on, said, s * 1_000L, from * 1_000L, held, nearMs = 1_000, car, 0f, waiting)

    @Test fun theCoachsWordsComeWhenItSaidThem() {
        assertEquals("No comments here yet.", at(9).sentence)
        assertEquals("one", at(10).sentence)
        assertFalse(at(14).soft); assertTrue(at(15).soft)
        assertEquals("they stay until the next", listOf("one", "two", "two"), listOf(29, 30, 500).map { at(it).sentence })
        assertTrue("each arrives anew, also with the same words", at(10).key != at(30).key)
    }

    /** What was said before the place playing goes on from belongs to another moment. */
    @Test fun nothingFromBeforeWherePlayingBegan() {
        assertEquals("No comments here yet.", at(12, from = 11).sentence)
        assertEquals("No comments here yet.", at(10, from = 10).sentence)
        assertEquals("two", at(31, from = 11).sentence)
    }

    @Test fun withTheCoachOffTheEngineSpeaksForItself() {
        assertEquals("Idling, steady.", at(12, on = false).sentence)
        assertEquals("One moment.", at(12, on = false, car = nothing, waiting = true).sentence)
        assertEquals("Nothing was recorded here.", at(12, on = false, car = nothing).sentence)
    }

    @Test fun whileTheCoachIsStillReading() = assertEquals("Reading the drive.", at(12, said = null).sentence)

    @Test fun aCarItCannotReadIsNamedWhateverTheSwitch() {
        val stranger = LiveSnapshot(false, 1073, 40, 0, null, null, null, null)
        for (on in listOf(true, false)) assertEquals("This car is new to Halfclutch.", at(12, on = on, car = stranger).sentence)
    }

    @Test fun underTheFingerTheNearestMomentIsShown() {
        assertEquals("one", at(9, held = true).sentence)
        assertEquals("Idling, steady.", at(10, held = true).sentence)
        assertEquals("two", at(26, held = true).sentence)
    }

    @Test fun theFingerLandsJustBeforeAMoment() {
        assertEquals(24_000L, landing(said, 27_400, nearMs = 1_000))
        assertEquals("nothing near", 20_000L, landing(said, 20_000, nearMs = 1_000))
        assertEquals("not before the start", 0L, landing(listOf(remark(3, 1, "x")), 1_000, nearMs = 1_000))
    }

    @Test fun stepsForWhoCannotDrag() {
        assertEquals(5_000L, step(said, 0, forward = true, lengthMs = 60_000))
        assertEquals("on, not to the same one again", 24_000L, step(said, 5_000, forward = true, lengthMs = 60_000))
        assertEquals(5_000L, step(said, 24_000, forward = false, lengthMs = 60_000))
        assertEquals("none left: half a minute", 60_000L, step(said, 40_000, forward = true, lengthMs = 60_000))
        assertEquals(0L, step(emptyList(), 10_000, forward = false, lengthMs = 60_000))
    }
}
