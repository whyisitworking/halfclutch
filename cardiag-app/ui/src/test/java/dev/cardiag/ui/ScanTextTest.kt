package dev.cardiag.ui

import dev.cardiag.recording.ScanState
import dev.cardiag.scan.ScanInfo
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

    private val modules = ScanState(running = true, engine = "off", phase = "modules", asked = 412, total = 600, modules = 1)

    @Test fun askingTheModules() {
        val t = text(modules)
        assertEquals("Engine off · 412 of 600 · 1 module" to "Less than a minute left", t.lines())
        assertEquals(ScanAction.PAUSE, t.action)
        assertEquals("Pause", t.action?.word)
        assertFalse(t.questions)
    }

    @Test fun aCarTheAppKnowsSaysItsEngineState() =
        assertEquals("Engine running · 412 of 600 · 1 module", text(modules.copy(engine = "running")).status)

    @Test fun timeLeftWhenLong() {
        assertEquals("About 5 minutes left", text(modules.copy(asked = 0, total = 3_000)).hint)
        assertEquals("About 2 hours left", text(modules.copy(asked = 0, total = 66_736)).hint)
    }

    @Test fun firstCheck() =
        assertEquals("Engine off · first check" to "One question to the engine, then a short wait", text(ScanState(running = true, engine = "off", phase = "first check")).lines())

    @Test fun findingModules() {
        val sweep = ScanState(running = true, engine = "off", phase = "sweep", part = 470, partTotal = 493, found = listOf(0x7E0), modules = 1)
        assertEquals("Engine off · finding modules · 470 of 493" to "Found so far: 7E0", text(sweep).lines())
        assertEquals("None found yet", text(sweep.copy(found = emptyList(), modules = 0)).hint)
        assertEquals("Found so far: 7D0, 7E0", text(sweep.copy(found = listOf(0x7D0, 0x7E0))).hint)
    }

    @Test fun thousandsAreGrouped() =
        assertEquals("Engine off · 1,240 of 66,736 · 2 modules", text(modules.copy(asked = 1_240, total = 66_736, modules = 2)).status)

    @Test fun theLongPartAsksForTheEngine() =
        assertEquals("Start the engine: the next part takes about an hour", text(modules.copy(next = "Start the engine: the next part takes about an hour")).hint)

    @Test fun paused() {
        val t = text(modules.copy(running = false, status = "paused: paused", canStart = true))
        assertEquals("Paused · 412 of 600 · 1 module" to "Continue picks up at question 413", t.lines())
        assertEquals(ScanAction.CONTINUE, t.action)
        assertEquals("Continue", t.action?.word)
    }

    @Test fun aPausedSweepCountsItsOwnQuestions() {
        val sweep = ScanState(status = "paused: paused", canStart = true, engine = "off", phase = "sweep", part = 93, partTotal = 492, asked = 94)
        assertEquals("Paused · finding modules · 93 of 492" to "Continue picks up at question 94", text(sweep).lines())
    }

    @Test fun pausedByTheCarSaysWhy() {
        val moved = modules.copy(running = false, status = "paused: moving", canStart = false, why = "Stop the car first")
        assertEquals("Paused · 412 of 600 · 1 module" to "Park the car to continue", text(moved).lines())
        assertNull("nothing to press while it cannot run", text(moved).action)
        assertEquals("Plug in the adapter to continue", text(moved.copy(status = "paused: unplugged", why = "No board")).hint)
        assertEquals("The adapter came out", text(moved.copy(status = "paused: unplugged", why = null, canStart = true)).hint)
    }

    @Test fun done() {
        val t = text(ScanState(status = "done", engine = "off", modules = 1, answers = 52, next = "Start the engine and scan again", canStart = true))
        assertEquals("Scan done · 1 module · 52 answers" to "Start the engine and scan again", t.lines())
        assertEquals(ScanAction.AGAIN, t.action)
        assertEquals("Scan again", t.action?.word)
        assertEquals("" to null, text(ScanState(status = "done", engine = "running", modules = 2, answers = 1)).let { it.hint to it.action })
        assertEquals("Scan done · 2 modules · 1 answer", text(ScanState(status = "done", modules = 2, answers = 1)).status)
    }

    @Test fun aFailedFirstCheckStopsTheScan() =
        assertEquals(
            "Scan stopped · first check failed" to "The car's messages slowed while it was asked",
            text(ScanState(status = "done", firstCheck = "failed: bus disturbed", canStart = true)).lines(),
        )

    @Test fun refusals() {
        // while a press of Scan waits for the car
        fun why(w: String) = text(ScanState(why = w), wantsAnswers = true).let { Triple(it.status, it.hint, it.reason) }
        assertEquals(Triple("Not connected", "Plug in the adapter to scan", null), why("No board"))
        assertEquals(Triple("Board too old to ask", "Update the board to V1012 to scan", "This board only listens"), why("Board too old to ask"))
        assertEquals(Triple("Listening to the car…", "The scan starts once the car is known", "Nothing asked yet"), why("Listening to the car…"))
        assertEquals(Triple("Park the car first", "Stop the car, then tap Scan again", "Nothing is asked while the car moves"), why("Stop the car first"))
        assertEquals(Triple("Reading the car's speed…", "The scan starts once the car is known", "Nothing asked yet"), why("Reading the car's speed…"))
        assertEquals(Triple("The car is silent", "Tap Scan again once the car talks", "Nothing asked yet"), why("The car is silent"))
        assertEquals(Triple("Nowhere to keep scans", "The phone's storage could not be opened", null), why("Nowhere to keep scans"))
        assertNull("nothing to press while it waits", text(ScanState(why = "Listening to the car…"), wantsAnswers = true).action)
    }

    /** Ruling W: a press dropped by the car's state leaves Scan again to press, unless no press could help. */
    @Test fun aDroppedWishLeavesScanAgain() {
        assertEquals(ScanAction.AGAIN, text(ScanState(why = "Stop the car first")).action)
        assertEquals(ScanAction.AGAIN, text(ScanState(why = "The car is silent")).action)
        assertEquals("Tap Scan again to scan it", text(ScanState(why = "Listening to the car…")).hint)
        assertEquals(ScanAction.AGAIN, text(ScanState(why = "Listening to the car…")).action)
        assertNull(text(ScanState(why = "No board")).action)
        assertNull(text(ScanState(why = "Board too old to ask")).action)
    }

    /** Ruling W: opening the screen sends nothing for a scan paused or done in this run; only a tap goes on. */
    @Test fun openingAPausedOrDoneScanStartsNothing() {
        for (status in listOf("paused: paused", "paused: moving", "done")) {
            val s = ScanState(status = status, canStart = true)
            assertFalse(status, ScanWish.onOpen(s))
            assertEquals(status, ScanWish.Step(wanted = false, start = false), ScanWish.step(s, ScanWish.onOpen(s)))
            assertTrue("a tap on Continue or Scan again starts it", ScanWish.step(s, wanted = true).start)
        }
    }

    @Test fun openingWithNothingToShowAsksForAScan() {
        val s = ScanState(canStart = true)
        assertTrue(ScanWish.onOpen(s))
        assertEquals(ScanWish.Step(wanted = false, start = true), ScanWish.step(s, true))
        assertFalse("a scan running is not asked for again", ScanWish.onOpen(ScanState(running = true)))
    }

    /** A press waits while the car is being got to know, and then starts the scan. */
    @Test fun theWishOutlivesListening() {
        var wanted = ScanWish.onOpen(ScanState(why = "Listening to the car…"))
        for (why in listOf("Listening to the car…", "Reading the car's speed…", null)) {
            val step = ScanWish.step(ScanState(why = why), wanted)
            assertEquals(false, step.start); wanted = step.wanted
        }
        assertTrue(wanted)
        assertTrue(ScanWish.step(ScanState(canStart = true), wanted).start)
    }

    /** Ruling W: "Stop the car first" drops the press, so the first check is not sent at the next red light. */
    @Test fun aMovingCarDropsTheWish() {
        for (why in listOf("Stop the car first", "No board", "Board too old to ask", "Park the car first", "The car is silent")) {
            val step = ScanWish.step(ScanState(why = why), wanted = true)
            assertEquals(why, ScanWish.Step(wanted = false, start = false), step)
            assertFalse("the car stopped: nothing until a tap", ScanWish.step(ScanState(canStart = true), step.wanted).start)
        }
    }

    @Test fun anotherCarsQuestionsKeepTheWish() =
        assertEquals(ScanWish.Step(wanted = true, start = false), ScanWish.step(ScanState(canStart = true, needsAnswers = true), true))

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
        assertEquals("It was being shared; Continue once that is done", text(modules.copy(running = false, status = "paused: sharing", canStart = true)).hint)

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
        assertEquals("Park the car first", text(ScanState(canStart = true, needsAnswers = true, why = "Park the car first"), true).status)
        assertFalse("only when a scan was asked for", text(ready).questions)
    }

    @Test fun earlierScans() {
        val zone = ZoneId.of("Asia/Kolkata")
        val info = ScanInfo("s", "car", startedAtMs = 1_797_858_600_000, engine = "off", modules = listOf("7E0"), status = "done")
        assertEquals("21 Dec, 18:40", scanTitle(info, zone))
        assertEquals("engine off · 1 module · 52 answers", scanLine(info, 52))
        assertEquals("engine running · 2 modules · 1 answer", scanLine(info.copy(engine = "running", modules = listOf("7E0", "7D0")), 1))
        assertEquals("engine off · paused · 1 module", scanLine(info.copy(status = "paused: moving"), null))
        assertEquals("engine off · first check failed", scanLine(info.copy(firstCheck = "failed: no reply", modules = emptyList()), 0))
    }
}
