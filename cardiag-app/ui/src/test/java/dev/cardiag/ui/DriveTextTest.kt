package dev.cardiag.ui

import dev.cardiag.drive.DriveInfo
import org.junit.Assert.assertEquals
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
}
