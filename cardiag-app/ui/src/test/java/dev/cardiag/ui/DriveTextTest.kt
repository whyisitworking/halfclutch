package dev.cardiag.ui

import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.DriveCoach
import dev.cardiag.coach.LessonReview
import dev.cardiag.drive.DriveInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class DriveTextTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test fun days() {
        assertEquals("Today", dayText(today, today))
        assertEquals("Yesterday", dayText(today.minusDays(1), today))
        assertEquals("12 December", dayText(LocalDate.of(2026, 12, 12), today))
        assertEquals("31 December 2025", dayText(LocalDate.of(2025, 12, 31), today))
    }

    @Test fun titles() {
        val zone = ZoneId.of("Asia/Kolkata")
        val drive = DriveInfo("1", 1_797_705_265_871, lengthMs = 900_000)
        assertEquals("Today, 12:04 am", driveTitle(drive, today, zone, Locale.UK))
        assertEquals("Sample, today, 12:04 am", driveTitle(drive.copy(demo = true), today, zone, Locale.UK))
    }

    @Test fun lengths() {
        assertEquals("15 min", lengthText(881_000)); assertEquals("1 h 5 min", lengthText(3_900_000)); assertEquals("40 s", lengthText(40_400))
    }

    @Test fun howTheDriveWent() {
        val item = CoachSummary.Item("r", "Smooth starts", "All smooth.")
        fun summary(well: Int, improve: Int) = CoachSummary(0, 20, "20 minutes in town", List(well) { item }, List(improve) { item })
        val lesson = LessonReview("throttle", "Throttle control", "20 minutes in town", emptyList(), "Fewer jabs.", "keep it gentle")
        assertEquals("Two things went well, one to improve.", coachLine(DriveCoach(summary(2, 1), null)))
        assertEquals("One thing to improve.", coachLine(DriveCoach(summary(0, 1), null)))
        assertEquals("Nothing to say this time.", coachLine(DriveCoach(summary(0, 0), null)))
        assertEquals("Lesson done: throttle control.", coachLine(DriveCoach(summary(2, 1), lesson)))
        assertEquals("Lesson done: throttle control.", coachLine(DriveCoach(null, lesson)))
        assertNull(coachLine(DriveCoach(null, null)))
        assertNull(coachLine(null))
    }
}
