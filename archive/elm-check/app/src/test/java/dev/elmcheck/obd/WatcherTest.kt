package dev.elmcheck.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatcherTest {

    private class Run(val samples: List<Sample>, val session: ElmSession, val watcher: Watcher)

    private fun watch(profile: FakeElm.Profile, blocks: List<Int>, cycles: Int): Run = runBlocking {
        var clock = 0L
        val session = ElmSession(FakeElm(profile, sleep = { clock += it }), now = { clock })
        val scanner = Scanner(session, sleep = { clock += it })
        assertNull(scanner.prepare())
        val watcher = Watcher(session, scanner, now = { clock })
        watcher.choose(blocks)
        val samples = mutableListOf<Sample>()
        for (n in 1..cycles) watcher.cycle(n) { samples += it }
        Run(samples, session, watcher)
    }

    @Test fun readsSupportBitmap() {
        // The simulated car's 0100 reply is BE 3E B8 11.
        val run = watch(FakeElm.Profile.GENUINE, listOf(1), 1)
        val supported = runBlocking { run.watcher.supportedPids() }
        assertTrue(supported.containsAll(setOf(0x01, 0x04, 0x05, 0x0C, 0x0D, 0x11, 0x20)))
        assertTrue(0x02 !in supported && 0x10 !in supported)
    }

    @Test fun logsDecodedValuesAndRawBlocksAndDropsWhatDoesNotAnswer() {
        val run = watch(FakeElm.Profile.GENUINE, listOf(0x01, 0x02, 0x03), 3)
        // Only RPM answers among the simulated car's values; 21 03 is refused.
        assertEquals(listOf("rpm"), run.watcher.pids.map { it.name })
        assertEquals(listOf("2101", "2102"), run.watcher.blocks)
        assertEquals(9, run.samples.size)
        val rpm = run.samples.first { it.name == "rpm" }
        assertTrue(rpm.value.toString(), rpm.value!! in 800.0..860.0)
        val block = run.samples.first { it.request == "2101" }
        assertEquals(42, block.declared)
        assertEquals(42, block.data.size)
        // Things dropped after the first cycle are not asked for again.
        assertEquals(1, run.session.log.count { it.command == "2103" })
        assertTrue(run.samples.zipWithNext().all { (a, b) -> a.atMs <= b.atMs })
    }

    @Test fun fiveFrameCloneLogsTheBytesItCanRead() {
        val run = watch(FakeElm.Profile.FIVE_FRAME_CLONE, listOf(0x01), 2)
        val blocks = run.samples.filter { it.request == "2101" }
        assertEquals(2, blocks.size)
        assertTrue(blocks.all { it.declared == 42 && it.data.size == 34 })
    }

    @Test fun onlyReadServicesAreSent() {
        val run = watch(FakeElm.Profile.FIVE_FRAME_CLONE, listOf(0x01, 0x02), 2)
        val services = run.session.log.map { it.command }.filterNot { it.startsWith("AT") }.map { it.take(2) }.toSet()
        assertEquals(setOf("01", "21"), services)
    }

    @Test fun csvRowsAndBlockListParsing() {
        val s = Sample(1234, 2, "010C", "rpm", 812.5, "rpm", 4, listOf(0x41, 0x0C, 0x0C, 0xB2))
        assertEquals("1234,2,010C,rpm,812.50,rpm,4,41 0C 0C B2", s.toCsv())
        assertEquals(Sample.CSV_HEADER.split(",").size, s.toCsv().split(",").size)
        assertEquals(listOf(0x01, 0x0C, 0xF1), Watcher.parseBlocks("01, 0c  F1 01"))
        assertNull(Watcher.parseBlocks("01 2G"))
        assertNull(Watcher.parseBlocks("123"))
        assertEquals(12, Watcher.parseBlocks(Watcher.DEFAULT_BLOCKS)!!.size)
    }
}
