package dev.cardiag.ui

import dev.cardiag.coach.DriveCoach
import dev.cardiag.drive.DriveInfo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "Today, 12:04 am" */
internal fun driveTitle(drive: DriveInfo, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
    val at = Instant.ofEpochMilli(drive.startedAtMs).atZone(zone)
    val title = "${dayText(at.toLocalDate(), today)}, ${timeText(at, locale)}"
    return if (drive.demo) "Sample, " + title.replaceFirstChar { it.lowercase(locale) } else title
}

/** "12:04 am" */
internal fun timeText(at: ZonedDateTime, locale: Locale): String = at.format(DateTimeFormatter.ofPattern("h:mm a", locale)).lowercase(locale)

internal fun dayText(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH))
}

internal fun lengthText(ms: Long): String {
    val s = (ms + 500) / 1000
    val min = (s + 30) / 60
    return when {
        s < 60 -> "$s s"
        min < 60 -> "$min min"
        else -> "${min / 60} h ${min % 60} min"
    }
}

/** How the drive went, under its line in History: "Two things went well, one to improve." or "Lesson done: throttle control."; none without the coach's file. */
internal fun coachLine(coach: DriveCoach?): String? =
    coach?.let { doneLine(it.review, it.summary) }?.removePrefix("Drive done: ")?.replaceFirstChar { it.uppercase() }
