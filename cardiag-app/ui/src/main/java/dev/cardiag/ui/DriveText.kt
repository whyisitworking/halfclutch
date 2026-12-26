package dev.cardiag.ui

import dev.cardiag.coach.Lesson
import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.PastDrive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** "Today, 12:04 am" */
internal fun driveTitle(drive: DriveInfo, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
    val at = Instant.ofEpochMilli(drive.startedAtMs).atZone(zone)
    val title = Formats.dated(at, today, locale)
    return if (drive.demo) "Sample, " + title.replaceFirstChar { it.lowercase(locale) } else title
}

/** The same, as short as a caption beside the switch needs it: "23 Dec, 12:05 am". */
internal fun shortTitle(drive: DriveInfo, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
    val at = Instant.ofEpochMilli(drive.startedAtMs).atZone(zone)
    return "${Formats.shortDay(at.toLocalDate(), today)}, ${Formats.driveTime(at, locale)}"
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

/**
 * How a drive went, in one sentence, in History and on its own page (D66): how much went well, and the one thing to work
 * on next, the most frequent. Its page, which lists what went well, leaves that out for it to stay on one line ([short], D74).
 */
internal fun headline(drive: PastDrive, short: Boolean = false): String {
    val said = drive.said ?: return "Reading the drive."
    // another car, or one whose engine never ran
    if (said.isEmpty() && drive.shape?.rpm?.all { it == 0f } == true) return "There’s no engine speed here to learn from."
    if (said.isEmpty()) return "The coach had nothing to say."
    val good = said.count { it.reason.good }
    val next = groups(said, good = false).firstOrNull()?.reason?.next
    return listOfNotNull(
        if (good > 0 && !(short && next != null)) "$good good moment${if (good == 1) "" else "s"}." else null,
        if (next == null) "Nothing to work on." else "Next: $next.",
    ).joinToString(" ")
}

/** All the coach says of one kind about a drive, in the drive's order. */
internal data class Group(val reason: Reason, val remarks: List<Remark>) {
    val count get() = times(remarks.size)
}

/** The kinds that are [good] or that are not, the most frequent first. */
internal fun groups(said: List<Remark>, good: Boolean): List<Group> =
    said.filter { it.reason.good == good }.groupBy { it.reason }.map { Group(it.key, it.value) }.sortedByDescending { it.remarks.size }

internal fun times(n: Int) = if (n == 1) "1 time" else "$n times"

/** How the newest drive the coach has read went in what [lesson] is about, for its page; null with no such drive. */
internal fun lastTime(lesson: Lesson, drives: List<PastDrive>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String? {
    val drive = drives.firstOrNull { !it.info.demo && !it.said.isNullOrEmpty() } ?: return null
    val about = drive.said.orEmpty().filter { it.reason.lesson == lesson.id }
    val good = about.count { it.reason.good }
    val bad = about.size - good
    val went = listOfNotNull(if (bad > 0) "$bad to work on" else null, if (good > 0) "$good went well" else null).joinToString(", ").ifEmpty { "nothing heard" }
    return "${driveTitle(drive.info, today, zone, locale)}: $went."
}

/** Where a moment is played from: a little before it, to see how it came. */
internal const val LEAD_MS = 5_000L
