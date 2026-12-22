package dev.cardiag.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.TimeZone

class FormatsTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun days() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals("Today", Formats.day(today, today))
        assertEquals("Yesterday", Formats.day(today.minusDays(1), today))
        assertEquals("12 December", Formats.day(LocalDate.of(2026, 12, 12), today))
        assertEquals("31 December 2025", Formats.day(LocalDate.of(2025, 12, 31), today))
    }

    /** A drive's time follows the phone's language; a scan's is always English. */
    @Test fun driveAndScanTimes() {
        val at = ZonedDateTime.of(2026, 12, 22, 0, 4, 0, 0, zone)
        assertEquals("12:04 am", Formats.driveTime(at, Locale.UK))
        assertEquals("12:04 am", Formats.scanTime(at))
        assertEquals("1:36 pm", Formats.scanTime(at.withHour(13).withMinute(36)))
    }

    @Test fun lessonDaysAndTimes() {
        val today = LocalDate.of(2026, 12, 22)
        fun at(day: Int) = ZonedDateTime.of(2026, 12, day, 18, 40, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("today at 6:40 pm", Formats.lessonDayAndTime(at(22), today, zone, Locale.US))
        assertEquals("yesterday at 6:40 pm", Formats.lessonDayAndTime(at(21), today, zone, Locale.US))
        assertEquals("18 December at 6:40 pm", Formats.lessonDayAndTime(at(18), today, zone, Locale.US))
    }

    /** The phone's clock is said in the 12- or 24-hour style the phone gives, at the wall time of an elapsedRealtime moment. */
    @Test fun phoneClockIn12And24Hours() {
        val wall = ZonedDateTime.of(2026, 12, 22, 18, 40, 30, 0, zone).toInstant().toEpochMilli()
        fun style(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone(zone) }
        // the moment was 90 s before now
        assertEquals("6:39 PM", Formats.clockAt(style("h:mm a"), wall, 100_000, 10_000))
        assertEquals("18:39", Formats.clockAt(style("HH:mm"), wall, 100_000, 10_000))
        assertEquals("18:40", Formats.clockAt(style("HH:mm"), wall, 100_000, 100_000))
    }
}
