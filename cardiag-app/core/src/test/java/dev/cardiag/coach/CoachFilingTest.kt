package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoachFilingTest {
    private val summary = CoachSummary(0, 10, "Ten minutes in town.", emptyList(), emptyList())
    private val review = LessonReview("throttle", "Throttle control", "d", emptyList(), "c", "n")
    private val driving = CoachState(on = true, driving = true)
    private val ended = CoachState(on = true, summary = summary)

    /** Every look in turn, as (coach, drive being recorded); what was saved, in order. */
    private fun saved(vararg looks: Pair<CoachState, String?>) = looks.toList()
        .runningFold(CoachFiling()) { filing, (c, id) -> filing.next(c, id) }.mapNotNull { it.save }

    @Test fun aDriveRecordedThroughKeepsTheSummary() =
        assertEquals(listOf("a" to DriveCoach(summary, null)), saved(driving to "a", ended to "a", ended to null))

    @Test fun theCoachOffSavesNothing() = assertEquals(emptyList<Any>(), saved(CoachState() to "a", CoachState(summary = summary) to null))

    @Test fun nothingRecordedSavesNothing() = assertEquals(emptyList<Any>(), saved(driving to null, ended to null))

    @Test fun aRecordingBegunMidDriveGetsIt() =
        assertEquals(listOf("a" to DriveCoach(summary, null)), saved(driving to null, driving to "a", ended to "a"))

    @Test fun aRecordingStoppedBeforeTheEngineStillGetsIt() =
        assertEquals(listOf("a" to DriveCoach(summary, null)), saved(driving to "a", driving to null, ended to null))

    @Test fun theFirstRecordingWins() =
        assertEquals(listOf("a" to DriveCoach(summary, null)), saved(driving to "a", driving to null, driving to "b", ended to "b"))

    @Test fun aLessonDriveKeepsItsReview() =
        assertEquals(listOf("a" to DriveCoach(summary, review)), saved(driving to "a", ended.copy(review = review) to "a"))

    @Test fun savedOnceAndNotAgainOnTheNextChange() =
        assertEquals(1, saved(driving to "a", ended to "a", ended.copy(speaking = "x") to "a", ended to null).size)

    @Test fun aDriveThatEndedWithNothingSaidSavesNothing() =
        assertNull(CoachFiling("a").next(CoachState(), "a").save)
}
