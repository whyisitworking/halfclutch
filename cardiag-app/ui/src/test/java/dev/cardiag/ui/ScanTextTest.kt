package dev.cardiag.ui

import dev.cardiag.asking.ModuleProgress
import dev.cardiag.asking.ScanProgress
import dev.cardiag.recording.ScanRefusal
import dev.cardiag.recording.ScanState
import dev.cardiag.scan.CheckFail
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The words of the Scans list and a scan session (D54), as drawn on website/page.html. */
class ScanTextTest {
    private val engine = 0x7E0
    private val reading = ScanProgress(
        step = 3, sweepAsked = 738, sweepTotal = 738,
        modules = listOf(
            ModuleProgress(0x7E0, 656, 656, null, done = true),
            ModuleProgress(0x7C6, 400, 524, 0x21, done = false),
            ModuleProgress(0x7D1, 0, 529, null, done = false),
        ),
    )
    private val done = ScanProgress(
        step = 4, sweepAsked = 738, sweepTotal = 738, mode22 = listOf(0x7C6),
        modules = listOf(ModuleProgress(0x7E0, 656, 656, null, true), ModuleProgress(0x7C6, 524, 524, null, true)),
    )

    private fun view(progress: ScanProgress?, status: ScanStatus?, running: Boolean = false, longSweep: Boolean = false, answers: Int? = 127, check: FirstCheck? = FirstCheck.Passed) =
        ScanView("1797883561655", 1797883561655, status, running, progress, check, ScanEngine.OFF, answers, longSweep, secondsLeft = 300, engineId = engine)

    @Test fun aListRowSaysHowFarItGotAndWhetherItCompleted() {
        val stopped = scanRow(view(reading, ScanStatus.Paused(PauseWhy.PULLED_OUT)))
        assertEquals("Stopped", stopped.word)
        assertEquals("At step 3 of 3 · the phone lost the adapter", stopped.line)
        assertEquals(1f, stopped.bars[0]); assertEquals(1f, stopped.bars[1])
        assertTrue(stopped.bars[2] in 0.5f..0.9f)
        val running = scanRow(view(reading, ScanStatus.Running, running = true))
        assertEquals("Running", running.word); assertTrue(running.running)
        assertEquals("Step 3 of 3 · reading the modules", running.line)
        val complete = scanRow(view(done, ScanStatus.Done))
        assertEquals("Complete", complete.word)
        assertEquals("2 modules · 127 answers · long sweep not run", complete.line)
        assertEquals(listOf(1f, 1f, 1f), complete.bars)
        val failed = scanRow(view(ScanProgress(step = 1, firstCheckFailed = true), ScanStatus.Done, check = FirstCheck.Failed(CheckFail.NO_REPLY)))
        assertEquals("Stopped", failed.word)
        assertEquals(listOf(0f, 0f, 0f), failed.bars)
    }

    /** D54, confirmed by the user: each link drop by name, and what to do. */
    @Test fun theFourLinkDropsAreNamed() {
        assertEquals("The phone lost the adapter", pauseWords(PauseWhy.PULLED_OUT).first)
        assertEquals("Android said it was unplugged. The answers so far are kept. Check the cable, then press play", pauseWords(PauseWhy.PULLED_OUT).second)
        assertEquals("The phone could not read from the adapter", pauseWords(PauseWhy.READ_FAILED).first)
        assertEquals("The phone could not send to the adapter", pauseWords(PauseWhy.SEND_FAILED).first)
        assertEquals("The adapter stopped answering", pauseWords(PauseWhy.NOT_ANSWERING).first)
        assertTrue(pauseWords(PauseWhy.NOT_ANSWERING).second.startsWith("No reply to the phone's checks for about 3 s."))
        for (w in listOf(PauseWhy.READ_FAILED, PauseWhy.SEND_FAILED)) assertEquals("The answers so far are kept. Check the cable, then press play", pauseWords(w).second)
        assertEquals("The link to the adapter dropped", pauseWords(PauseWhy.UNPLUGGED).first)
    }

    @Test fun aSessionSaysWhichStepAndTheTimeLeft() {
        val s = ScanState(running = true)
        assertEquals(SessionText("Step 3 of 3 · reading the modules", "Engine off · about 5 minutes left"), sessionText(view(reading, ScanStatus.Running, running = true), s, false, null))
        val verifying = view(reading, ScanStatus.Running, running = true).copy(verifying = true)
        assertEquals("Checking it is the same car", sessionText(verifying, s, false, null).status)
        val paused = sessionText(view(reading, ScanStatus.Paused(PauseWhy.NOT_ANSWERING)), ScanState(canStart = true), false, null)
        assertEquals("Paused · the adapter stopped answering", paused.status)
        val doneText = sessionText(view(done, ScanStatus.Done), ScanState(canStart = true), false, null)
        assertEquals(SessionText("Scan complete · 2 modules · 127 answers", "The long sweep below is optional"), doneText)
        val noBoard = sessionText(view(reading, ScanStatus.Paused(PauseWhy.USER)), ScanState(id = "1797883561655", why = ScanRefusal.NO_BOARD), false, null)
        assertEquals("Plug in the adapter to go on", noBoard.hint)
        assertEquals(SessionText("Not connected", "Plug in the adapter to scan"), sessionText(null, ScanState(why = ScanRefusal.NO_BOARD), true, null))
        assertEquals("New car · nothing sent yet", sessionText(null, ScanState(canStart = true, needsAnswers = true), true, null).status)
    }

    @Test fun theStepsAndTheirModules() {
        val lines = steps(view(reading, ScanStatus.Running, running = true))
        assertEquals(listOf(StepState.DONE, StepState.DONE, StepState.RUNNING), lines.map { it.state })
        assertEquals("The engine answered", lines[0].detail)
        assertEquals("Found 3: 7E0, 7C6, 7D1", lines[1].detail)
        val m = lines[2].modules
        assertEquals(ModuleLine("7E0", "Engine", "656 asked", now = false, waiting = false), m[0])
        assertEquals(ModuleLine("7C6", "", "Mode 21 · 400 of 524", now = true, waiting = false), m[1])
        assertEquals(ModuleLine("7D1", "", "waiting", now = false, waiting = true), m[2])
        assertTrue(lines[2].fraction!! in 0f..1f)
        val paused = steps(view(reading, ScanStatus.Paused(PauseWhy.USER)))
        assertEquals(StepState.PAUSED, paused[2].state)
        assertFalse("nothing red while paused", paused[2].modules[1].now)
        val next = steps(view(reading.copy(modules = reading.modules + ModuleProgress(0x7D2, 0, 529, 0x01, false)), ScanStatus.Paused(PauseWhy.USER)))
        assertEquals("next", next[2].modules[3].right)
        val notYet = steps(null)
        assertEquals(listOf(StepState.WAITING, StepState.WAITING, StepState.WAITING), notYet.map { it.state })
        assertEquals("Every read-only question, one module at a time", notYet[2].detail)
        val skipped = steps(view(reading, ScanStatus.Running, running = true, check = FirstCheck.NotNeeded))
        assertEquals("Passed on an earlier scan", skipped[0].detail)
    }

    @Test fun theLongSweepStartsOnlyOnceTheStepsAreDoneWithTheEngineRunning() {
        assertFalse(longText(view(reading, ScanStatus.Running, running = true), ScanState(canStart = false)).button)
        val off = longText(view(done, ScanStatus.Done), ScanState(canStart = true, engine = ScanEngine.OFF))
        assertTrue(off.button); assertFalse("the engine is off", off.startable)
        assertTrue(off.text.contains("7C6") && off.text.contains("About 1 hour") && off.text.endsWith("so the battery is not drained."))
        assertTrue(longText(view(done, ScanStatus.Done), ScanState(canStart = true, engine = ScanEngine.RUNNING)).startable)
        val running = longText(view(done.copy(longAsked = 12_400, longTotal = 65_532), ScanStatus.Running, running = true, longSweep = true), ScanState(running = true))
        assertEquals("running", running.word); assertTrue(running.playable); assertFalse(running.button)
        assertTrue(running.text.endsWith("12,400 of 65,532"))
        val none = longText(view(done.copy(mode22 = emptyList()), ScanStatus.Done), ScanState(canStart = true))
        assertFalse(none.button)
    }

    @Test fun theTitleIsTheDayAndTimeAsInHistory() {
        val zone = ZoneId.of("Asia/Kolkata")
        assertEquals("22 December, 1:36 am", scanTitle(1797883561655, LocalDate.of(2026, 12, 30), zone))
        assertEquals("Today, 1:36 am", scanTitle(1797883561655, LocalDate.of(2026, 12, 22), zone))
        assertEquals("New scan", scanTitle(null, LocalDate.of(2026, 12, 22), zone))
    }

    @Test fun theListLead() {
        assertEquals("Plug in the adapter to start a scan." to null, listLead(connected = false, empty = false))
        assertTrue(listLead(connected = true, empty = true).let { (lead, hint) -> lead == "No scans yet." && hint!!.startsWith("Tap New scan session") })
        assertEquals(null to null, listLead(connected = true, empty = false))
    }

    @Test fun numbersAreGroupedAsOnThePage() {
        assertEquals("66,736", number(66_736))
        assertEquals("1,31,072", number(131_072))
        assertEquals("999", number(999))
    }

    /** "No room" only when the phone ran out of space; any other failure is said plainly. */
    @Test fun aShareThatFailedSaysWhy() {
        assertEquals("No room to pack it", shareWord("1", Sharing(failed = "1", noRoom = true)))
        assertEquals("Could not pack it", shareWord("1", Sharing(failed = "1")))
        assertEquals("Share", shareWord("2", Sharing(failed = "1", noRoom = true)))
        assertEquals("Packing…", shareWord("1", Sharing(packing = "1")))
        assertEquals("Scan in use", shareWord("1", Sharing(inUse = "1")))
    }
}
