package dev.cardiag.ui

import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.DriveShape
import dev.cardiag.recording.PastDrive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class DriveTextTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test fun titles() {
        val zone = ZoneId.of("Asia/Kolkata")
        val drive = DriveInfo("1", 1_797_705_265_871, lengthMs = 900_000)
        assertEquals("Today, 12:04 am", driveTitle(drive, today, zone, Locale.UK))
        assertEquals("Sample, today, 12:04 am", driveTitle(drive.copy(demo = true), today, zone, Locale.UK))
    }

    @Test fun lengths() {
        assertEquals("15 min", lengthText(881_000)); assertEquals("1 h 5 min", lengthText(3_900_000)); assertEquals("40 s", lengthText(40_400))
    }

    private val zone = ZoneId.of("Asia/Kolkata")
    private val info = DriveInfo("1", 1_797_705_265_871, lengthMs = 900_000)
    private val good = Reason.entries.first { it.good }
    private val bad = Reason.entries.filter { !it.good }

    /** The coach's remarks of these reasons, a second apart. */
    private fun said(vararg reasons: Reason) = reasons.mapIndexed { i, r -> Remark(i * 1_000L + 500, i * 1_000L, r, "words") }
    private fun drive(said: List<Remark>?, shape: DriveShape? = null, info: DriveInfo = this.info) = PastDrive(info, shape, said, emptyList())

    @Test fun shortTitles() {
        fun at(day: Int) = shortTitle(info, LocalDate.of(2026, 12, day), zone, Locale.UK)
        assertEquals(listOf("Today, 12:04 am", "Yesterday, 12:04 am", "20 Dec, 12:04 am"), listOf(20, 21, 25).map(::at))
    }

    @Test fun howTheDriveWent() {
        assertEquals("2 good moments. Next: ${bad[1].next}.", headline(drive(said(bad[0], good, bad[1], good, bad[1]))))
        assertEquals("1 good moment. Nothing to work on.", headline(drive(said(good))))
        assertEquals("its page lists what went well", "Next: ${bad[0].next}.", headline(drive(said(bad[0], good)), short = true))
        assertEquals("1 good moment. Nothing to work on.", headline(drive(said(good)), short = true))
        assertEquals("Next: ${bad[0].next}.", headline(drive(said(bad[0]))))
        assertEquals("The coach had nothing to say.", headline(drive(emptyList())))
        assertEquals("There’s no engine speed here to learn from.", headline(drive(emptyList(), DriveShape(FloatArray(4), FloatArray(4)))))
        assertEquals("Reading the drive.", headline(drive(null)))
    }

    @Test fun whatTheCoachSaidIsGatheredByKind() {
        val said = said(bad[0], good, bad[1], bad[1])
        val groups = groups(said, good = false)
        assertEquals("the most frequent first", listOf(bad[1] to "2 times", bad[0] to "1 time"), groups.map { it.reason to it.count })
        assertEquals("in the drive's order", listOf(2_000L, 3_000L), groups[0].remarks.map { it.momentMs })
        assertEquals(listOf(good), groups(said, good = true).map { it.reason })
    }

    /** A lesson's page tells of the newest drive the coach has read, its own examples aside. */
    @Test fun howALessonWentLastTime() {
        val lesson = LessonBook.load().lesson(bad[0].lesson)!!
        val other = Reason.entries.first { it.lesson != lesson.id }
        val newer = drive(null, info = info.copy(id = "2"))
        fun last(vararg drives: PastDrive) = lastTime(lesson, drives.toList(), today, zone, Locale.UK)
        assertEquals("Today, 12:04 am: 2 to work on.", last(newer, drive(said(bad[0], other, bad[0]))))
        assertEquals("Today, 12:04 am: nothing heard.", last(drive(said(other))))
        assertEquals(null, last(newer, drive(said(bad[0]), info = info.copy(demo = true))))
    }
}
