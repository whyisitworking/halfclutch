package dev.cardiag.ui

import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Level
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
