package dev.cardiag.ui

import android.content.Context
import android.os.SystemClock
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * Every day and time the app shows, in one place. They differ today, and stay so until one of each is chosen (M4):
 * a drive's time follows the phone's language, a scan's is English, and the coach's follows the phone's 12- or 24-hour
 * setting.
 */
object Formats {
    /** "Today", "Yesterday", "12 December", "31 December 2025" */
    internal fun day(day: LocalDate, today: LocalDate): String = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH))
    }

    /** A drive's "12:04 am", in the phone's language. */
    internal fun driveTime(at: ZonedDateTime, locale: Locale): String = at.format(DateTimeFormatter.ofPattern("h:mm a", locale)).lowercase(locale)

    /** A scan's "1:36 am", in English. */
    internal fun scanTime(at: ZonedDateTime): String = at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).lowercase()

    /** When a lesson was practised: "today at 6:40 pm", "18 December at 6:40 pm". */
    internal fun lessonDayAndTime(wallMs: Long, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val at = Instant.ofEpochMilli(wallMs).atZone(zone)
        return "${day(at.toLocalDate(), today).replaceFirstChar { it.lowercase(locale) }} at ${driveTime(at, locale)}"
    }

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

    /** The phone's own time of day, in its 12- or 24-hour style, at an elapsedRealtime moment. */
    fun phoneClock(context: Context): (Long) -> String = { ms -> clockAt(DateFormat.getTimeFormat(context), System.currentTimeMillis(), SystemClock.elapsedRealtime(), ms) }

    /** The elapsedRealtime moment [ms] in [format], the wall clock being [wallNowMs] when elapsedRealtime is [elapsedNowMs]. */
    internal fun clockAt(format: java.text.DateFormat, wallNowMs: Long, elapsedNowMs: Long, ms: Long): String = format.format(Date(wallNowMs - (elapsedNowMs - ms)))
}
