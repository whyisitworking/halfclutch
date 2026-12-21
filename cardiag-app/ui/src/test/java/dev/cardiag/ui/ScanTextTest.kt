package dev.cardiag.ui

import dev.cardiag.asking.ScanPlan
import dev.cardiag.recording.NextStep
import dev.cardiag.recording.ScanRefusal
import dev.cardiag.recording.ScanState
import dev.cardiag.scan.CheckFail
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** The words of the Scan screen, as D49 and the design spec's Global Constraints give them. */
class ScanTextTest {
    private fun text(s: ScanState, wantsAnswers: Boolean = false, parked: Boolean? = null, engine: Boolean? = null) = scanText(s, wantsAnswers, parked, engine)
    private fun ScanText.lines() = status to hint

    private val modules = ScanState(running = true, engine = ScanEngine.OFF, phase = ScanPlan.Phase.MODULES, asked = 412, total = 600, modules = 1)

    @Test fun askingTheModules() {
        val t = text(modules)
        assertEquals("Engine off · 412 of 600 · 1 module" to "Less than a minute left", t.lines())
        assertEquals(ScanAction.PAUSE, t.action)
        assertEquals("Pause", t.action?.word)
        assertFalse(t.questions)
    }

    @Test fun aCarTheAppKnowsSaysItsEngineState() =
        assertEquals("Engine running · 412 of 600 · 1 module", text(modules.copy(engine = ScanEngine.RUNNING)).status)

    @Test fun timeLeftWhenLong() {
        assertEquals("About 5 minutes left", text(modules.copy(asked = 0, total = 3_000)).hint)
        assertEquals("About 2 hours left", text(modules.copy(asked = 0, total = 66_736)).hint)
    }

    @Test fun firstCheck() =
        assertEquals("Engine off · first check" to "One question to the engine, then a short wait", text(ScanState(running = true, engine = ScanEngine.OFF, phase = ScanPlan.Phase.FIRST_CHECK)).lines())

    @Test fun findingModules() {
        val sweep = ScanState(running = true, engine = ScanEngine.OFF, phase = ScanPlan.Phase.SWEEP, part = 470, partTotal = 493, found = listOf(0x7E0), modules = 1)
        assertEquals("Engine off · finding modules · 470 of 493" to "Found so far: 7E0", text(sweep).lines())
        assertEquals("None found yet", text(sweep.copy(found = emptyList(), modules = 0)).hint)
        assertEquals("Found so far: 7D0, 7E0", text(sweep.copy(found = listOf(0x7D0, 0x7E0))).hint)
    }

    @Test fun thousandsAreGrouped() =
        assertEquals("Engine off · 1,240 of 66,736 · 2 modules", text(modules.copy(asked = 1_240, total = 66_736, modules = 2)).status)

    @Test fun theLongPartAsksForTheEngine() =
        assertEquals("Start the engine: the next part takes about an hour", text(modules.copy(next = NextStep.START_ENGINE_FOR_LONG_PART)).hint)

    @Test fun paused() {
        val t = text(modules.copy(running = false, status = ScanStatus.Paused(PauseWhy.USER), canStart = true))
        assertEquals("Paused · 412 of 600 · 1 module" to "Continue picks up at question 413", t.lines())
        assertEquals(ScanAction.CONTINUE, t.action)
        assertEquals("Continue", t.action?.word)
    }

    @Test fun aPausedSweepCountsItsOwnQuestions() {
        val sweep = ScanState(status = ScanStatus.Paused(PauseWhy.USER), canStart = true, engine = ScanEngine.OFF, phase = ScanPlan.Phase.SWEEP, part = 93, partTotal = 492, asked = 94)
        assertEquals("Paused · finding modules · 93 of 492" to "Continue picks up at question 94", text(sweep).lines())
    }

    @Test fun pausedByTheCarSaysWhy() {
        val moved = modules.copy(running = false, status = ScanStatus.Paused(PauseWhy.MOVING), canStart = false, why = ScanRefusal.MOVING)
        assertEquals("Paused · 412 of 600 · 1 module" to "Park the car to continue", text(moved).lines())
        assertNull("nothing to press while it cannot run", text(moved).action)
        assertEquals("Plug in the adapter to continue", text(moved.copy(status = ScanStatus.Paused(PauseWhy.UNPLUGGED), why = ScanRefusal.NO_BOARD)).hint)
        assertEquals("The adapter came out", text(moved.copy(status = ScanStatus.Paused(PauseWhy.UNPLUGGED), why = null, canStart = true)).hint)
    }

    @Test fun done() {
        val t = text(ScanState(status = ScanStatus.Done, engine = ScanEngine.OFF, modules = 1, answers = 52, next = NextStep.START_ENGINE_AND_SCAN_AGAIN, canStart = true))
        assertEquals("Scan done · 1 module · 52 answers" to "Start the engine and scan again", t.lines())
        assertEquals(ScanAction.AGAIN, t.action)
        assertEquals("Scan again", t.action?.word)
        assertEquals("" to null, text(ScanState(status = ScanStatus.Done, engine = ScanEngine.RUNNING, modules = 2, answers = 1)).let { it.hint to it.action })
        assertEquals("Scan done · 2 modules · 1 answer", text(ScanState(status = ScanStatus.Done, modules = 2, answers = 1)).status)
    }

    @Test fun aFailedFirstCheckStopsTheScan() =
        assertEquals(
            "Scan stopped · first check failed" to "The car's messages slowed while it was asked",
            text(ScanState(status = ScanStatus.Done, firstCheck = FirstCheck.Failed(CheckFail.BUS_DISTURBED), canStart = true)).lines(),
        )

    @Test fun refusals() {
        // while a press of Scan waits for the car
        fun why(w: ScanRefusal) = text(ScanState(why = w), wantsAnswers = true).let { Triple(it.status, it.hint, it.reason) }
        assertEquals(Triple("Not connected", "Plug in the adapter to scan", null), why(ScanRefusal.NO_BOARD))
        assertEquals(Triple("Board too old to ask", "Update the board to V1012 to scan", "This board only listens"), why(ScanRefusal.BOARD_TOO_OLD))
        assertEquals(Triple("Listening to the car…", "The scan starts once the car is known", "Nothing asked yet"), why(ScanRefusal.LISTENING))
        assertEquals(Triple("Park the car first", "Stop the car, then tap Scan again", "Nothing is asked while the car moves"), why(ScanRefusal.MOVING))
        assertEquals(Triple("Reading the car's speed…", "The scan starts once the car is known", "Nothing asked yet"), why(ScanRefusal.READING_SPEED))
        assertEquals(Triple("The car is silent", "Tap Scan again once the car talks", "Nothing asked yet"), why(ScanRefusal.CAR_SILENT))
        assertEquals(Triple("Nowhere to keep scans", "The phone's storage could not be opened", null), why(ScanRefusal.NOWHERE_TO_KEEP))
        assertNull("nothing to press while it waits", text(ScanState(why = ScanRefusal.LISTENING), wantsAnswers = true).action)
    }

    /** Ruling W: a press dropped by the car's state leaves Scan again to press, unless no press could help. */
    @Test fun aDroppedWishLeavesScanAgain() {
        assertEquals(ScanAction.AGAIN, text(ScanState(why = ScanRefusal.MOVING)).action)
        assertEquals(ScanAction.AGAIN, text(ScanState(why = ScanRefusal.CAR_SILENT)).action)
        assertEquals("Tap Scan again to scan it", text(ScanState(why = ScanRefusal.LISTENING)).hint)
        assertEquals(ScanAction.AGAIN, text(ScanState(why = ScanRefusal.LISTENING)).action)
        assertNull(text(ScanState(why = ScanRefusal.NO_BOARD)).action)
        assertNull(text(ScanState(why = ScanRefusal.BOARD_TOO_OLD)).action)
    }

    @Test fun groupedAsThePage() {
        assertEquals("999", number(999)); assertEquals("66,736", number(66_736)); assertEquals("1,31,072", number(131_072))
        assertEquals("12,34,56,789", number(123_456_789))
    }

    @Test fun shareWords() {
        assertEquals("Share", shareWord("a", Sharing()))
        assertEquals("Packing…", shareWord("a", Sharing(packing = "a")))
        assertEquals("Scan in use", shareWord("a", Sharing(inUse = "a")))
        assertEquals("No room to pack it", shareWord("a", Sharing(failed = "a")))
        assertEquals("Share", shareWord("b", Sharing(inUse = "a")))
    }

    @Test fun aRefusedContinueSaysWhy() =
        assertEquals("It was being shared; Continue once that is done", text(modules.copy(running = false, status = ScanStatus.Paused(PauseWhy.SHARING), canStart = true)).hint)

    @Test fun aNewCarIsAskedTwoQuestionsFirst() {
        val ready = ScanState(canStart = true, needsAnswers = true)
        val t = text(ready, wantsAnswers = true)
        assertTrue(t.questions)
        assertEquals("New car · nothing sent yet" to "Two questions first", t.lines())
        assertNull(t.action)
        assertFalse("parked and the engine first", t.startable)
        assertFalse(text(ready, true, parked = true).startable)
        assertTrue(text(ready, true, parked = true, engine = false).startable)
        val no = text(ready, true, parked = false, engine = true)
        assertEquals("Park the car first" to "The scan goes no further without a yes", no.lines())
        assertFalse(no.startable)
        assertEquals("Park the car first", text(ScanState(canStart = true, needsAnswers = true, why = ScanRefusal.NOT_PARKED), true).status)
        assertFalse("only when a scan was asked for", text(ready).questions)
    }

    @Test fun earlierScans() {
        val zone = ZoneId.of("Asia/Kolkata")
        val info = ScanInfo("s", "car", startedAtMs = 1_797_858_600_000, engine = ScanEngine.OFF, modules = listOf("7E0"), status = ScanStatus.Done)
        assertEquals("21 Dec, 18:40", scanTitle(info, zone))
        assertEquals("engine off · 1 module · 52 answers", scanLine(info, 52))
        assertEquals("engine running · 2 modules · 1 answer", scanLine(info.copy(engine = ScanEngine.RUNNING, modules = listOf("7E0", "7D0")), 1))
        assertEquals("engine off · paused · 1 module", scanLine(info.copy(status = ScanStatus.Paused(PauseWhy.MOVING)), null))
        assertEquals("engine off · first check failed", scanLine(info.copy(firstCheck = FirstCheck.Failed(CheckFail.NO_REPLY), modules = emptyList()), 0))
    }
}
