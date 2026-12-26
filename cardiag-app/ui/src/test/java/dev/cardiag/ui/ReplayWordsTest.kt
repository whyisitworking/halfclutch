package dev.cardiag.ui

import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.live.LiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sentence of a past drive at each moment: the coach's, as it would have been said, or the engine's own. */
class ReplayWordsTest {
    private val running = LiveSnapshot(true, 0, 17, 0, 780f, 0f, .12f, 88f)
    private val nothing = LiveSnapshot(true, 0, 17, 0, null, null, null, null)
    /** Five words long, so that it stands for 5.5 s. */
    private fun remark(atS: Int, momentS: Int, act: String) = Remark(atS * 1_000L, momentS * 1_000L, Reason.WAIT, "a b c d e", act, "why")
    private val said = listOf(remark(10, 8, "one"), remark(30, 27, "two"))

    private fun at(s: Int, from: Int = 0, mode: CoachMode = CoachMode.SPEAKS, said: List<Remark>? = this.said, held: Boolean = false, car: LiveSnapshot = running, waiting: Boolean = false, coming: Int? = null, pressed: Pressed? = null) =
        replayWords("Working on everything", mode, said, coming?.times(1_000L), s * 1_000L, from * 1_000L, held, nearMs = 1_000, car, 0f, waiting, pressed)

    @Test fun theCoachsWordsComeWhenItSaidThemAndGoAgain() {
        assertEquals(listOf("No comments yet.", "", "one", "one", "", "", "two"), listOf(4, 5, 10, 15, 16, 29, 30).map { at(it).title })
        assertEquals("why", at(10).under)
        assertEquals("Working on everything", at(16).under)
        assertTrue("each arrives anew, also with the same words", at(10).key != at(30).key && at(10).arrives)
    }

    /** What was said before the place playing goes on from belongs to another moment. */
    @Test fun nothingFromBeforeWherePlayingBegan() {
        assertEquals("No comments yet.", at(12, from = 11).title)
        assertEquals("No comments yet.", at(10, from = 10).title)
        assertEquals("two", at(31, from = 11).title)
    }

    @Test fun aMomentGoneToIsNamedBeforeItComes() {
        at(24, from = 22, coming = 27).let { assertEquals("Coming up." to Reason.WAIT.title, it.title to it.under) }
        assertEquals("two", at(30, from = 22, coming = 27).title)
        assertEquals("not from far away", "", at(20, from = 1, coming = 27).title)
    }

    @Test fun withTheCoachOffTheEngineSpeaksForItself() {
        assertEquals("Idling, steady.", at(12, mode = CoachMode.OFF).title)
        assertEquals("One moment.", at(12, mode = CoachMode.OFF, car = nothing, waiting = true).title)
        assertEquals("Nothing recorded here.", at(12, mode = CoachMode.OFF, car = nothing).title)
    }

    @Test fun whileTheCoachIsStillReading() = assertEquals("Reading the drive.", at(12, said = null).title)

    @Test fun aCarItCannotReadIsNamedWhateverTheSwitch() {
        val stranger = LiveSnapshot(false, 1073, 40, 0, null, null, null, null)
        for (mode in CoachMode.entries) assertEquals("New to Halfclutch.", at(12, mode = mode, car = stranger).title)
    }

    @Test fun underTheFingerTheNearestMomentIsShown() {
        assertEquals("one", at(9, held = true).title)
        assertEquals("Idling, steady.", at(10, held = true).title)
        assertEquals("two", at(26, held = true).title)
    }

    @Test fun theFingerLandsJustBeforeAMoment() {
        assertEquals(24_000L, landing(said, 27_400, nearMs = 1_000))
        assertEquals("nothing near", 20_000L, landing(said, 20_000, nearMs = 1_000))
        assertEquals("not before the start", 0L, landing(listOf(remark(3, 1, "x")), 1_000, nearMs = 1_000))
    }

    /** What was said before a press does not come back after it, playing or paused, and what comes later is news. */
    @Test fun aPressEndsWhatWasSaidBefore() {
        fun press(s: Int, over: Boolean = false) = Pressed(LiveWords("Coach silent.", ""), s * 1_000L, over)
        assertEquals("one", at(11).title)
        assertEquals("Coach silent.", at(11, mode = CoachMode.SILENT, pressed = press(11)).title)
        assertEquals("", at(11, mode = CoachMode.SILENT, pressed = press(11, over = true)).title)
        assertEquals("nor that there were none", "", at(3, pressed = press(2, over = true)).title)
        assertEquals("two", at(30, mode = CoachMode.SILENT, pressed = press(29)).title)
        assertEquals("off, it stays told", "Coach silent.", at(30, mode = CoachMode.OFF, pressed = press(29)).title)
        assertEquals(listOf(false, true), listOf(CoachMode.SPEAKS, CoachMode.SILENT).map { at(11, mode = it).announced })
    }

    /** The arrows go from comment to comment; those that come close together are not passed over (D73). */
    @Test fun theArrows() {
        val stops = listOf(5_000L, 24_000L, 24_800L)
        fun go(at: Long, forward: Boolean) = step(stops, at, forward, lengthMs = 60_000)
        assertEquals(listOf(5_000L, 24_000L, 24_800L, null), listOf(0L, 5_000L, 24_000L, 24_800L).map { go(it, true) })
        assertEquals(listOf(24_000L, 5_000L, 0L, null), listOf(24_800L, 24_000L, 5_000L, 0L).map { go(it, false) })
        assertEquals("the one just played comes again", 24_800L, go(27_000, false))
        assertEquals("unless it has only begun", 5_000L, go(24_700, false))
        assertEquals("two at one moment", 5_000L, step(listOf(5_000, 9_000, 9_000), 9_000, false, 60_000))
        assertEquals("before the first", 8_000L, step(listOf(50_000), 38_000, false, 60_000))
    }

    @Test fun theArrowsWithoutComments() {
        fun go(at: Long, forward: Boolean) = step(emptyList(), at, forward, lengthMs = 60_000)
        assertEquals(listOf(40_000L, 60_000L, null), listOf(10_000L, 40_000L, 60_000L).map { go(it, true) })
        assertEquals(listOf(10_000L, 0L, null), listOf(40_000L, 10_000L, 0L).map { go(it, false) })
        assertEquals(MarkWords("30 s", "at a time"), stepWords(emptyList(), 0))
    }

    @Test fun whichCommentItIsAt() {
        val stops = listOf(5_000L, 24_000L)
        assertEquals(listOf("2", "1 of 2", "2 of 2"), listOf(4_999L, 5_000L, 59_000L).map { stepWords(stops, it).label })
        assertEquals("comment", stepWords(listOf(5_000), 0).hint)
    }
}
