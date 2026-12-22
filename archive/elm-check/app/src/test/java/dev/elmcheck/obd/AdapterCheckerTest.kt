package dev.elmcheck.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdapterCheckerTest {

    private fun runAgainst(profile: FakeElm.Profile, seed: Long = 7): Report = runBlocking {
        var clock = 0L
        val fake = FakeElm(profile, seed, sleep = { clock += it })
        val session = ElmSession(fake, now = { clock })
        AdapterChecker(session, CheckConfig(speedTestMs = 5_000, multiFrameRepeats = 10), now = { clock }).run()
            .also { println(it.toText(session.transcript()).lines().take(60).joinToString("\n")) }
    }

    private fun Report.status(title: String) = results.single { it.title == title }.status

    @Test fun genuineAdapterPassesEverything() {
        val r = runAgainst(FakeElm.Profile.GENUINE)
        assertEquals(Verdict.GOOD, r.verdict)
        assertTrue(r.results.toString(), r.results.all { it.status == Status.PASS })
        assertEquals(listOf("Mode 21 (KWP2000)", "Service 1A (KWP2000 ECU id)"), r.extendedServices)
        assertTrue(r.protocol.contains("CAN 11-bit 500"))
        assertTrue((r.requestsPerSecond ?: 0.0) > 30)
    }

    @Test fun badCloneIsCaught() {
        for (seed in 1L..20L) {
            val r = runAgainst(FakeElm.Profile.BAD_CLONE, seed)
            assertEquals("seed $seed", Verdict.BAD, r.verdict)
            assertEquals(Status.WARN, r.status("Rejects made-up commands"))
            assertEquals(Status.FAIL, r.status("ECU addressing"))
            // Lost frames must be caught by at least one of the frame-sensitive checks.
            val frameChecks = listOf("Multi-frame reply (VIN)", "Extended data (Mode 21/22)", "Speed and stability")
            assertTrue("seed $seed", frameChecks.any { r.status(it) == Status.FAIL })
            assertTrue("seed $seed", r.status("Speed and stability") != Status.PASS)
        }
    }

    @Test fun cloneThatNeedsSpacedFramesIsRescued() {
        val r = runAgainst(FakeElm.Profile.SLOW_CLONE)
        assertEquals(Verdict.GOOD_WITH_WORKAROUND, r.verdict)
        val ext = r.results.single { it.title == "Extended data (Mode 21/22)" }
        assertEquals(Status.WARN, ext.status)
        assertTrue(ext.summary, ext.summary.contains("10 ms gap"))
        // Replacing the adapter's own flow control without a gap must have been tried first, and failed.
        assertTrue(ext.details.toString(), ext.details.any { it.contains("ATFCSD300000") })
        // The long read is repeated with the working setting still switched on.
        assertEquals(Status.PASS, r.status("Speed and stability"))
    }

    @Test fun cloneThatHoldsFiveFramesIsReadWithManualFlowControl() {
        val r = runAgainst(FakeElm.Profile.FIVE_FRAME_CLONE)
        assertEquals(Verdict.GOOD_WITH_WORKAROUND, r.verdict)
        val ext = r.results.single { it.title == "Extended data (Mode 21/22)" }
        assertEquals(Status.WARN, ext.status)
        assertTrue(ext.summary, ext.summary.contains("the app sending all flow control"))
        assertTrue(ext.details.toString(), ext.details.any { it.contains("✓ 2101 → 42 bytes in 7 frames") })
        val stability = r.results.single { it.title == "Speed and stability" }
        assertEquals(stability.toString(), Status.PASS, stability.status)
        assertTrue(stability.details.toString(), stability.details.any { it.contains("2101 repeated 10×: 10 clean") })
    }

    @Test fun retriesStayReadOnly() = runBlocking {
        var clock = 0L
        val fake = FakeElm(FakeElm.Profile.FIVE_FRAME_CLONE, sleep = { clock += it })
        val session = ElmSession(fake, now = { clock })
        AdapterChecker(session, CheckConfig(speedTestMs = 1_000, multiFrameRepeats = 3), now = { clock }).run()
        val sent = session.log.map { it.command }.filterNot { it.startsWith("AT") }.toSet()
        assertTrue(sent.toString(), sent.any { it == "3004000000000000" })
        // Every data frame is either a flow-control continue or a request for an allowed read service.
        assertTrue(sent.toString(), sent.all { c ->
            if (c.length == 16) c.startsWith("30") || c.substring(2, 4).toInt(16) in ReadOnlyGuard.allowedServices
            else c.take(2).toInt(16) in ReadOnlyGuard.allowedServices
        })
    }

    @Test fun noCarMeansNoCarVerdict() = runBlocking {
        val silent = object : ElmTransport {
            override suspend fun send(command: String, timeoutMs: Long) =
                if (command.startsWith("AT")) (if (command == "ATZ") "ELM327 v1.5" else "OK") else "SEARCHING...\rUNABLE TO CONNECT"
            override fun close() = Unit
        }
        val r = AdapterChecker(ElmSession(silent)).run()
        assertEquals(Verdict.NO_CAR, r.verdict)
        assertEquals(9, r.results.size)
        assertEquals(Status.SKIP, r.status("Speed and stability"))
    }
}
