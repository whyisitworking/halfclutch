package dev.cardiag.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Every day and time the app shows, in one place. They differ today, and stay so until one of each is chosen (M4):
 * a drive's time follows the phone's language, and a scan's is English.
 */
object Formats {
    /** "Today", "Yesterday", "12 December", "31 December 2025" */
    internal fun day(day: LocalDate, today: LocalDate): String = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH))
    }

    /** "Today", "Yesterday", "12 Dec", "31 Dec 2025" */
    internal fun shortDay(day: LocalDate, today: LocalDate): String =
        if (day == today || day == today.minusDays(1)) day(day, today) else day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy", Locale.ENGLISH))

    /** A drive's "12:04 am", in the phone's language. */
    internal fun driveTime(at: ZonedDateTime, locale: Locale): String = at.format(DateTimeFormatter.ofPattern("h:mm a", locale)).lowercase(locale)

    /** A scan's "1:36 am", in English. */
    internal fun scanTime(at: ZonedDateTime): String = at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).lowercase()

    /** When the engine was checked, on the live screen: "just now", "6:02 pm", "20 December, 6:02 pm". */
    internal fun checkTime(atMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val at = Instant.ofEpochMilli(atMs).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return when {
            nowMs - atMs in 0 until JUST_NOW_MS -> "just now"
            at.toLocalDate() == today -> driveTime(at, locale)
            else -> dated(at, today, locale)
        }
    }

    /** With its day always, for a check of any day: "Today, 6:02 pm", "20 December, 6:02 pm". */
    internal fun dated(at: ZonedDateTime, today: LocalDate, locale: Locale) = "${day(at.toLocalDate(), today)}, ${driveTime(at, locale)}"

    private const val JUST_NOW_MS = 2 * 60_000L
}
