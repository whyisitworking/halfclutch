package dev.cardiag.ui

import dev.cardiag.recording.RecorderState
import dev.cardiag.words.Hearing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveModelTest {
    private var now = 0L
    private val model = LiveModel { now }
    private val recording = RecorderState(recording = true, savedMs = 5_000)
    private val stopped = recording.copy(recording = false)

    private var showing = LiveModel.Showing()

    private fun kept(marks: Int = 0, words: Int = 0) = Kept(marks, words, 0, Hearing())
    private fun saved(state: RecorderState) = model.saved(state, showing).savedMs
    private fun notice(kept: Kept) = model.notice(kept, showing)

    /** The screen is shown, with [state] and [kept] as they are now. */
    private fun shown(state: RecorderState, kept: Kept) {
        showing = LiveModel.Showing()
        saved(state); notice(kept)
    }

    @Test fun savedShowsForFourSecondsOncePerDrive() {
        shown(RecorderState(), kept())
        assertNull(saved(RecorderState()))
        assertEquals("while recording", 5_000L, saved(recording))
        now = 10_000
        assertEquals("just after", 5_000L, saved(stopped))
        now = 13_999
        assertEquals(5_000L, saved(stopped))
        now = 14_000
        assertNull(saved(stopped))
        now = 30_000
        assertNull("not again", saved(stopped))
    }

    @Test fun savedIsNotShownWhenTheScreenIsShownAgain() {
        shown(recording, kept())
        saved(recording)
        now = 1_000
        saved(stopped)
        shown(stopped, kept())
        assertNull(saved(stopped))
    }

    @Test fun aDriveThatEndedBeforeTheScreenWasShownIsNotSaid() {
        shown(stopped, kept())
        assertNull(saved(stopped))
    }

    @Test fun eachDriveIsSavedOnce() {
        shown(recording, kept())
        saved(recording); saved(stopped)
        now = 1_000
        val second = RecorderState(recording = true, savedMs = 0)
        assertEquals("a new drive shows its own", 0L, saved(second))
        now = 2_000
        assertEquals(0L, saved(second.copy(recording = false)))
        now = 6_000
        assertNull(saved(second.copy(recording = false)))
    }

    @Test fun aNoticeShowsForAMomentOnceWhatWasAskedIsDone() {
        shown(RecorderState(), kept())
        assertNull(notice(kept()))
        assertEquals("Moment saved", notice(kept(marks = 1)))
        now = 1_799
        assertEquals("Moment saved", notice(kept(marks = 1)))
        now = 1_800
        assertNull(notice(kept(marks = 1)))
    }

    @Test fun aNewNoticeTakesThePlaceOfTheLast() {
        shown(RecorderState(), kept())
        notice(kept(marks = 1))
        now = 1_000
        assertEquals("Words saved", notice(kept(marks = 1, words = 1)))
        now = 2_500
        assertEquals("held from its own start", "Words saved", notice(kept(marks = 1, words = 1)))
        now = 2_800
        assertNull(notice(kept(marks = 1, words = 1)))
    }

    @Test fun nothingIsToldOfWhatWasDoneBeforeTheScreenWasShown() {
        shown(RecorderState(), kept(marks = 3))
        assertNull(notice(kept(marks = 3)))
    }

    /** A change that says nothing hides what was being said, as before. */
    @Test fun aChangeWithNothingToSayEndsTheNotice() {
        shown(RecorderState(), kept())
        notice(kept(marks = 1))
        assertNull(notice(Kept(1, 0, 0, Hearing(listening = true))))
    }
}
