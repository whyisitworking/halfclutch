package dev.cardiag.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class FormatsTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun days() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals("Today", Formats.day(today, today))
        assertEquals("Yesterday", Formats.day(today.minusDays(1), today))
        assertEquals("12 December", Formats.day(LocalDate.of(2026, 12, 12), today))
        assertEquals("31 December 2025", Formats.day(LocalDate.of(2025, 12, 31), today))
    }

    @Test fun shortDays() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals("Yesterday", Formats.shortDay(today.minusDays(1), today))
        assertEquals("12 Dec", Formats.shortDay(LocalDate.of(2026, 12, 12), today))
        assertEquals("31 Dec 2025", Formats.shortDay(LocalDate.of(2025, 12, 31), today))
    }

    /** A drive's time follows the phone's language; a scan's is always English. */
    @Test fun driveAndScanTimes() {
        val at = ZonedDateTime.of(2026, 12, 22, 0, 4, 0, 0, zone)
        assertEquals("12:04 am", Formats.driveTime(at, Locale.UK))
        assertEquals("12:04 am", Formats.scanTime(at))
        assertEquals("1:36 pm", Formats.scanTime(at.withHour(13).withMinute(36)))
    }
}
