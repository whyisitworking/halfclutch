package dev.cardiag.ui

import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Practice
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class LessonTextTest {
    private val book = LessonBook.load()
    private val practised = mapOf("brakes" to Practice("brakes", 1_000L, 30, emptyMap(), emptyMap()))

    private fun rows(coolantC: Float? = null, chosen: String? = null, practising: Boolean = false) =
        lessonRows(book, practised::get, coolantC, chosen, practising) { "18 December at 6:40 pm" }.associateBy { it.id }

    @Test fun everyLessonInTheBooksOrder() {
        val rows = lessonRows(book, { null }, null, null, false) { "" }
        assertEquals(book.lessons.map { it.id }, rows.map { it.id })
        assertEquals("Throttle control", rows[0].title)
        assertEquals("Smooth on the accelerator.", rows[0].line)
    }

    @Test fun notPractisedYet() = assertEquals("Not practised yet", rows()["throttle"]!!.`when`)

    @Test fun practisedWhen() = assertEquals("Practised 18 December at 6:40 pm", rows()["brakes"]!!.`when`)

    @Test fun chosenForTheNextDrive() {
        val row = rows(chosen = "brakes")["brakes"]!!
        assertEquals("Chosen for the next drive", row.`when`)
        assertFalse(row.dimmed)
    }

    @Test fun practisingOnThisDrive() {
        val rows = rows(chosen = "brakes", practising = true)
        assertEquals("Practising on this drive", rows["brakes"]!!.`when`)
        assertEquals("Not practised yet", rows["throttle"]!!.`when`)
    }

    @Test fun warmUpIsDimmedWhenTheEngineIsWarm() {
        val row = rows(coolantC = 70f)["warm-up"]!!
        assertEquals("Your engine is warm now", row.`when`)
        assertTrue(row.dimmed)
        assertTrue("only warm-up needs a cold engine", rows(coolantC = 89f).values.filter { it.dimmed }.map { it.id } == listOf("warm-up"))
    }

    @Test fun warmUpIsOpenWhenColdOrUnknown() {
        for (coolantC in listOf(null, 69.9f)) {
            val row = rows(coolantC)["warm-up"]!!
            assertEquals("Not practised yet", row.`when`)
            assertFalse(row.dimmed)
        }
    }

    @Test fun dayAndTimes() {
        val zone = ZoneId.of("Asia/Kolkata")
        val today = LocalDate.of(2026, 12, 22)
        fun at(day: Int) = ZonedDateTime.of(2026, 12, day, 18, 40, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("today at 6:40 pm", dayAndTime(at(22), today, zone, Locale.US))
        assertEquals("yesterday at 6:40 pm", dayAndTime(at(21), today, zone, Locale.US))
        assertEquals("18 December at 6:40 pm", dayAndTime(at(18), today, zone, Locale.US))
    }

    @Test fun anExamplePlaysOnlyWithNoAdapterConnected() {
        assertTrue(examplePlays(RecorderState()))
        assertFalse(examplePlays(RecorderState(link = Link.LISTENING)))
    }

    @Test fun theFootStopsTheLessonChosenOrPractised() {
        assertEquals("Stop the lesson", lessonFoot("throttle", "throttle"))
        assertEquals("Practise on the next drive", lessonFoot("throttle", "brakes"))
        assertEquals("Practise on the next drive", lessonFoot("throttle", null))
    }
}
