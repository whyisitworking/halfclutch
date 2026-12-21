package dev.cardiag.ui

import dev.cardiag.coach.CoachState
import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.Level
import dev.cardiag.live.LiveSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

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
        assertEquals(listOf("The coach needs a car Cardiag can read."), coachSheet(known.copy(known = false), names).lines)
        val sheet = coachSheet(known, names)
        assertEquals(
            listOf("Watches how you use the clutch, brake, accelerator and gears, and tells you about it. It can’t see the road.", "Voice while driving", levelLine(Level.RARE), "It may speak about") + names + "Five more habits wait for the summary, because traffic often explains them.",
            sheet.lines,
        )
        assertEquals(true, sheet.settings)
    }

    @Test fun levelLines() {
        assertEquals("Silent: says nothing. Watches, and sums up after the drive.", levelLine(Level.SILENT))
        assertEquals("Rare: only habits that harm the car right then, each at most once a drive, and never while braking, turning or changing gear.", levelLine(Level.RARE))
        assertEquals("Often: may repeat, and mentions the rest when you stop.", levelLine(Level.OFTEN))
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

    @Test fun pipNumbers() {
        val s = LiveSnapshot.Empty.copy(known = true, engine = 1240f, effort = .18f)
        assertEquals(listOf("1,240 rpm", "18 % effort"), pipReadout(s, connected = true, Locale.UK).map { (n, unit) -> "$n $unit" })
        assertEquals("rounded to tens, as on the main screen", "1,240", pipReadout(s.copy(engine = 1244f), connected = true, Locale.UK)[0].first)
        val none = pipReadout(s, connected = false, Locale.UK)
        assertEquals(listOf("rpm", "% effort"), none.map { it.second })
        assertEquals("no numbers without the car", false, none.any { (n, _) -> n.any(Char::isDigit) })
    }
}
