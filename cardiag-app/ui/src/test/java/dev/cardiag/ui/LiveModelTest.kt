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

    private fun kept(marks: Int = 0, words: Int = 0) = Kept(marks, words, 0, Hearing())

    @Test fun savedShowsForFourSecondsOncePerDrive() {
        model.shown(RecorderState(), kept())
        assertNull(model.saved(RecorderState()).savedMs)
        assertEquals("while recording", 5_000L, model.saved(recording).savedMs)
        now = 10_000
        assertEquals("just after", 5_000L, model.saved(stopped).savedMs)
        now = 13_999
        assertEquals(5_000L, model.saved(stopped).savedMs)
        now = 14_000
        assertNull(model.saved(stopped).savedMs)
        now = 30_000
        assertNull("not again", model.saved(stopped).savedMs)
    }

    @Test fun savedIsNotShownWhenTheScreenIsShownAgain() {
        model.shown(recording, kept())
        model.saved(recording)
        now = 1_000
        model.saved(stopped)
        model.shown(stopped, kept())
        assertNull(model.saved(stopped).savedMs)
    }

    @Test fun aDriveThatEndedBeforeTheScreenWasShownIsNotSaid() {
        model.shown(stopped, kept())
        assertNull(model.saved(stopped).savedMs)
    }

    @Test fun eachDriveIsSavedOnce() {
        model.shown(recording, kept())
        model.saved(recording); model.saved(stopped)
        now = 1_000
        val second = RecorderState(recording = true, savedMs = 0)
        assertEquals("a new drive shows its own", 0L, model.saved(second).savedMs)
        now = 2_000
        assertEquals(0L, model.saved(second.copy(recording = false)).savedMs)
        now = 6_000
        assertNull(model.saved(second.copy(recording = false)).savedMs)
    }

    @Test fun aNoticeShowsForAMomentOnceWhatWasAskedIsDone() {
        model.shown(RecorderState(), kept())
        assertNull(model.notice(kept()))
        assertEquals("Moment saved", model.notice(kept(marks = 1)))
        now = 1_799
        assertEquals(model.notice(kept(marks = 1)), "Moment saved")
        now = 1_800
        assertNull(model.notice(kept(marks = 1)))
    }

    @Test fun aNewNoticeTakesThePlaceOfTheLast() {
        model.shown(RecorderState(), kept())
        model.notice(kept(marks = 1))
        now = 1_000
        assertEquals("Words saved", model.notice(kept(marks = 1, words = 1)))
        now = 2_500
        assertEquals("held from its own start", "Words saved", model.notice(kept(marks = 1, words = 1)))
        now = 2_800
        assertNull(model.notice(kept(marks = 1, words = 1)))
    }

    @Test fun nothingIsToldOfWhatWasDoneBeforeTheScreenWasShown() {
        model.shown(RecorderState(), kept(marks = 3))
        assertNull(model.notice(kept(marks = 3)))
    }

    /** A change that says nothing hides what was being said, as before. */
    @Test fun aChangeWithNothingToSayEndsTheNotice() {
        model.shown(RecorderState(), kept())
        model.notice(kept(marks = 1))
        assertNull(model.notice(Kept(1, 0, 0, Hearing(listening = true))))
    }
}
