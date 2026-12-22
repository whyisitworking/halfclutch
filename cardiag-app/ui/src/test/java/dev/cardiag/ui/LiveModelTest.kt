package dev.cardiag.ui

import dev.cardiag.coach.CoachState
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.words.Hearing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveModelTest {
    private var now = 0L
    private val model = LiveModel { now }
    private val plugged = RecorderState(Link.LISTENING)
    private val recording = plugged.copy(recording = true)
    private val saved = plugged.copy(savedMs = 5_000)

    private var showing = LiveModel.Showing()
    private val coach = CoachState()

    private fun kept(marks: Int = 0, words: Int = 0) = Kept(marks, words, 0, Hearing())
    private fun notice(kept: Kept) = model.notice(kept, showing)
    private fun at(ms: Long, state: RecorderState, c: CoachState = coach) { now = ms; model.follow(state, c) }

    /** The screen is shown, with [kept] as it is now. */
    private fun shown(kept: Kept) {
        showing = LiveModel.Showing()
        notice(kept)
    }

    @Test fun aRecordingThatEndsIsRememberedOnce() {
        at(0, plugged); assertNull(model.ended)
        at(1_000, recording); assertNull(model.ended)
        at(9_000, saved)
        assertEquals(LiveModel.Ended(9_000, 5_000, coached = false), model.ended)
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

    @Test fun whetherTheCoachWatchedTheRecording() {
        val driving = coach.copy(driving = true)
        at(0, recording, driving); at(1_000, recording, coach); at(2_000, saved)
        assertEquals("some of it", true, model.ended?.coached)
        at(3_000, recording); at(4_000, saved)
        assertEquals("none of the next", false, model.ended?.coached)
    }

    @Test fun anAdapterPluggedInAgainStartsAfresh() {
        at(0, recording.copy(link = Link.NONE, paused = true))
        at(1_000, saved.copy(link = Link.NONE))
        assertEquals("stopped with the cable out", 1_000L, model.ended?.atMs)
        at(2_000, saved)
        assertNull(model.ended)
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
