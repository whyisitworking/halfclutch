package dev.cardiag.ui

import dev.cardiag.check.CheckState
import dev.cardiag.check.EngineCheck
import dev.cardiag.coach.CoachState
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.words.Hearing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveModelTest {
    private var now = 0L
    private val model = LiveModel({ now })
    private val plugged = RecorderState(Link.LISTENING)
    private val recording = plugged.copy(recording = true, driveId = "7")
    private val saved = plugged.copy(savedMs = 5_000)

    private var notices = Notices { now }
    private val coach = CoachState()

    private fun kept(marks: Int = 0, words: Int = 0) = Kept(marks, words, 0, Hearing())
    private fun notice(kept: Kept) = notices.of(kept)
    private fun at(ms: Long, state: RecorderState, c: CoachState = coach, check: CheckState = CheckState.Waiting) { now = ms; model.follow(state, c, check) }

    /** The screen is shown, with [kept] as it is now. */
    private fun shown(kept: Kept) {
        notices = Notices { now }
        notice(kept)
    }

    @Test fun autoRecordIsToldUntilADriveBeginsByItself() {
        model.untold = true
        now = 500; model.autoSet(); at(600, plugged)
        assertEquals(500L, model.autoSetMs)
        at(700, recording); assertNull(model.autoSetMs)
        assertEquals("this one was started by hand", true, model.untold)
        at(800, recording.copy(byItself = true)); assertEquals(false, model.untold)
    }

    @Test fun aRecordingThatEndsIsRememberedOnce() {
        at(0, plugged); assertNull(model.ended)
        at(1_000, recording); assertNull(model.ended)
        at(9_000, saved)
        assertEquals(LiveModel.Ended(9_000, 5_000, "7"), model.ended)
        at(12_000, saved.copy(drives = 3))
        assertEquals("not from each later change", 9_000L, model.ended?.atMs)
        at(20_000, recording)
        assertNull("until the next one", model.ended)
    }

    @Test fun whatWasSavedBeforeTheAppLookedIsNoNews() {
        at(0, saved)
        assertNull(model.ended)
    }

    @Test fun aDriveThatCouldNotBeSavedIsNotSaid() {
        at(0, recording)
        at(1_000, plugged.copy(storageFailed = true))
        assertNull(model.ended)
    }

    /** The coach's result is said with "Saved." only of the drive that was. */
    @Test fun theCoachsNextDriveIsAnother() {
        val driving = coach.copy(driving = true)
        at(0, recording, driving)
        at(1_000, saved, driving)
        assertEquals("the same drive goes on", 1_000L, model.ended?.atMs)
        at(2_000, saved, coach)
        assertEquals("and ends", 1_000L, model.ended?.atMs)
        at(3_000, saved, driving)
        assertNull(model.ended)
    }

    @Test fun aDriveLookedAtIsNoNews() {
        at(0, recording); at(1_000, saved)
        model.opened()
        assertNull(model.ended)
        at(2_000, saved.copy(drives = 3)); assertNull(model.ended)
    }

    @Test fun anAdapterPluggedInAgainStartsAfresh() {
        at(0, recording.copy(link = Link.NONE, paused = true))
        at(1_000, saved.copy(link = Link.NONE))
        assertEquals("stopped with the cable out", 1_000L, model.ended?.atMs)
        at(2_000, saved)
        assertNull(model.ended)
    }

    /** From when each trouble began, so that it can be shown first and then give way to the coach. */
    @Test fun sinceWhenSomethingWentWrong() {
        val low = recording.copy(storageLow = true)
        at(0, recording); assertNull(model.troubleSinceMs)
        at(1_000, low); at(2_000, low.copy(marks = 1))
        assertEquals(1_000L, model.troubleSinceMs)
        at(3_000, plugged.copy(storageFailed = true))
        assertEquals("another trouble", 3_000L, model.troubleSinceMs)
        at(4_000, recording); assertNull(model.troubleSinceMs)
    }

    private val none = CheckState.Done(EngineCheck(0, emptyList(), complete = true))
    private val silent = plugged.copy(link = Link.SILENT)

    /** The check says nothing of a silent car, and gives its answer back when the car is heard again: the screen shows one answer all along. */
    @Test fun theChecksAnswerOutlastsAShortSilence() {
        at(0, plugged, check = none); assertEquals(none, model.check())
        at(10_000, plugged); assertEquals("the check looks first", none, model.check())
        at(10_050, silent)
        now = 40_000; assertEquals(none, model.check())
        at(50_000, plugged); assertEquals("heard again, and not told yet", none, model.check())
        at(50_200, plugged, check = none); assertEquals(none, model.check())
    }

    @Test fun anAnswerThatDoesNotComeBackIsLetGo() {
        at(0, plugged, check = none); at(1_000, silent)
        now = 61_000; assertEquals("a car silent for a minute", CheckState.Waiting, model.check())
        at(70_000, plugged, check = none); at(71_000, silent); at(80_000, plugged)
        now = 80_999; assertEquals(none, model.check())
        now = 81_000; assertEquals("the check has nothing to give back", CheckState.Waiting, model.check())
        at(90_000, plugged, check = none); at(91_000, plugged.copy(link = Link.NONE)); at(91_500, plugged)
        assertEquals("an adapter plugged in again may be in another car", CheckState.Waiting, model.check())
        at(92_000, plugged, check = CheckState.Checking); at(92_100, plugged)
        assertEquals("a check that stopped is not an answer", CheckState.Waiting, model.check())
    }

    @Test fun sinceWhenTheCableIsOutAndTheCarSilent() {
        at(0, recording); assertNull(model.pausedAtMs)
        val out = recording.copy(link = Link.NONE, paused = true)
        at(5_000, out); at(6_000, out.copy(marks = 1))
        assertEquals(5_000L, model.pausedAtMs)
        at(7_000, recording); assertNull(model.pausedAtMs)
        at(8_000, recording.copy(link = Link.SILENT)); at(9_000, recording.copy(link = Link.SILENT, marks = 1))
        assertEquals(8_000L, model.quietSinceMs)
        at(9_500, recording); assertNull(model.quietSinceMs)
    }

    @Test fun aNoticeShowsForAMomentOnceWhatWasAskedIsDone() {
        shown(kept())
        assertNull(notice(kept()))
        assertEquals("Moment saved", notice(kept(marks = 1)))
        now = 1_799
        assertEquals("Moment saved", notice(kept(marks = 1)))
        now = 1_800
        assertNull(notice(kept(marks = 1)))
    }

    @Test fun aNewNoticeTakesThePlaceOfTheLast() {
        shown(kept())
        notice(kept(marks = 1))
        now = 1_000
        assertEquals("Words saved", notice(kept(marks = 1, words = 1)))
        now = 2_500
        assertEquals("held from its own start", "Words saved", notice(kept(marks = 1, words = 1)))
        now = 2_800
        assertNull(notice(kept(marks = 1, words = 1)))
    }

    @Test fun nothingIsToldOfWhatWasDoneBeforeTheScreenWasShown() {
        shown(kept(marks = 3))
        assertNull(notice(kept(marks = 3)))
    }

    /** A change that says nothing hides what was being said, as before. */
    @Test fun aChangeWithNothingToSayEndsTheNotice() {
        shown(kept())
        notice(kept(marks = 1))
        assertNull(notice(Kept(1, 0, 0, Hearing(listening = true))))
    }
}
