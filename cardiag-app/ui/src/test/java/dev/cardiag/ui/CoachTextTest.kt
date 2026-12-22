package dev.cardiag.ui

import dev.cardiag.coach.CoachState
import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.LessonReview
import dev.cardiag.coach.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoachTextTest {
    private val names = listOf(
        "Clutch held down while waiting", "Riding the clutch", "Slipping the clutch with power", "Straining at low revs", "Revving a cold engine",
    )
    private val known = CoachState(on = true, level = Level.RARE, known = true)

    @Test fun iconStates() {
        assertEquals(SpeakerIcon.OFF, speakerIcon(known.copy(on = false), connected = true))
        assertEquals(SpeakerIcon.SILENT, speakerIcon(known.copy(level = Level.SILENT), connected = true))
        assertEquals(SpeakerIcon.MAY_SPEAK, speakerIcon(known, connected = true))
        assertEquals(SpeakerIcon.MAY_SPEAK, speakerIcon(known.copy(level = Level.OFTEN), connected = true))
        assertEquals(SpeakerIcon.SPEAKING, speakerIcon(known.copy(speaking = "Next long stop, try neutral."), connected = true))
        assertEquals("grey without the car", SpeakerIcon.GREY, speakerIcon(known, connected = false))
        assertEquals("grey even while off", SpeakerIcon.GREY, speakerIcon(known.copy(on = false), connected = false))
        assertEquals("grey with a car Cardiag can't read", SpeakerIcon.GREY, speakerIcon(known.copy(known = false), connected = true))
    }

    @Test fun unknownCarSheet() {
        assertEquals(false, coachSheet(known.copy(known = false), names).settings)
        assertEquals("The coach needs a car Cardiag can read.", NEEDS_CAR)
        val sheet = coachSheet(known, names)
        assertEquals(true, sheet.settings)
        assertEquals(levelLine(Level.RARE), sheet.level)
        assertEquals(names, sheet.names)
        assertEquals("Watches how you use the clutch, brake, accelerator and gears, and tells you about it. It can’t see the road.", COACH_LEAD)
        assertEquals(listOf("Voice while driving", "It may speak about"), listOf(VOICE_LABEL, SPEAKS_LABEL))
        assertEquals("It speaks about more than these. Quick pull-aways and fast bends wait for the summary.", COACH_FOOT)
    }

    @Test fun theSheetNamesTheChosenLesson() {
        assertEquals(null, coachSheet(known, names).lesson)
        assertEquals("Lesson: Throttle control", coachSheet(known.copy(lesson = "Throttle control", lessonId = "throttle"), names).lesson)
        assertEquals("Stop the lesson", STOP_LESSON)
    }

    @Test fun theSheetSaysTheLessonSpeaksWhateverTheCoach() {
        assertEquals(null, coachSheet(known, names).lessonNote)
        assertEquals(
            "The lesson speaks on this drive even with the coach off or silent.",
            coachSheet(known.copy(on = false, level = Level.SILENT, lesson = "Throttle control", lessonId = "throttle"), names).lessonNote,
        )
    }

    @Test fun levelLines() {
        assertEquals("Silent: says nothing. Watches, and sums up after the drive.", levelLine(Level.SILENT))
        assertEquals("Rare: at most one remark in ten minutes, praise or advice, and never while braking, turning or changing gear.", levelLine(Level.RARE))
        assertEquals("Often: at most one remark a minute, praise or advice, and never while braking, turning or changing gear.", levelLine(Level.OFTEN))
    }

    @Test fun summarySectionsSkipEmpty() {
        val well = CoachSummary.Item("a", "No straining at low revs", "No straining in 31 pulls")
        val bad = CoachSummary.Item("b", "Clutch held down while waiting", "Clutch held down at 11 of 14 stops", "wears the clutch's release bearing; neutral and foot off saves it", "14:32")
        val quiet = bad.copy(ruleId = "c", title = "Braking just after accelerating", line = "Brake straight after power 37 of 92 times", reason = "wastes fuel and brakes", saidAt = "Not said aloud")
        val both = summarySheet(CoachSummary(0, 40, "40 minutes, mostly slow traffic", listOf(well), listOf(bad, quiet)))
        assertEquals("40 minutes, mostly slow traffic", both.description)
        assertEquals(listOf("Went well", "To improve"), both.sections.map { it.name })
        assertEquals(SummaryRow("No straining at low revs", "No straining in 31 pulls"), both.sections[0].rows[0])
        assertEquals(
            listOf(
                SummaryRow("Clutch held down while waiting", "Clutch held down at 11 of 14 stops. Wears the clutch's release bearing; neutral and foot off saves it. Said aloud at 14:32."),
                SummaryRow("Braking just after accelerating", "Brake straight after power 37 of 92 times. Wastes fuel and brakes. Not said aloud."),
            ),
            both.sections[1].rows,
        )
        assertEquals(listOf("To improve"), summarySheet(CoachSummary(0, 4, "4 minutes, town and open road", emptyList(), listOf(bad))).sections.map { it.name })
        assertEquals(listOf("Went well"), summarySheet(CoachSummary(0, 4, "4 minutes, town and open road", listOf(well), emptyList())).sections.map { it.name })
        assertEquals(emptyList<SummarySection>(), summarySheet(CoachSummary(0, 4, "4 minutes, town and open road", emptyList(), emptyList())).sections)
    }

    // the same line on the live car and on a past drive with the coach's file
    @Test fun theEngineOffLine() {
        val summary = CoachSummary(0, 20, "20 minutes in town", emptyList(), listOf(CoachSummary.Item("r", "Smooth starts", "One jab.")))
        val lesson = LessonReview("throttle", "Throttle control", "20 minutes in town", emptyList(), "Fewer jabs.", "keep it gentle")
        assertEquals("Drive done: one thing to improve.", doneLine(null, summary))
        assertEquals("Lesson done: throttle control.", doneLine(lesson, summary))
        assertNull(doneLine(null, null))
    }
}
