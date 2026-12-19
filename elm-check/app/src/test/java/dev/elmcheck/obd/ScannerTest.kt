package dev.elmcheck.obd

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannerTest {

    private class Run(val entries: List<ScanEntry>, val session: ElmSession, val scanner: Scanner)

    private fun scan(profile: FakeElm.Profile, done: Set<String> = emptySet()): Run = runBlocking {
        var clock = 0L
        val session = ElmSession(FakeElm(profile, sleep = { clock += it }), now = { clock })
        val scanner = Scanner(session, sleep = { clock += it })
        assertNull(scanner.prepare())
        val entries = mutableListOf<ScanEntry>()
        scanner.scan(done) { entries += it }
        Run(entries, session, scanner)
    }

    private fun List<ScanEntry>.found() = filter { it.kind == ScanEntry.Kind.FOUND }.associateBy { it.request }

    @Test fun goodAdapterFindsEveryIdInFull() {
        val run = scan(FakeElm.Profile.GENUINE)
        assertEquals(Scanner.requests.size, run.entries.size)
        val found = run.entries.found()
        assertEquals(setOf("2101", "2102", "1A90"), found.keys)
        assertEquals(42, found.getValue("2101").data.size)
        assertTrue(found.values.all { it.complete })
        assertFalse(run.scanner.shortBlocks)
        assertEquals(ScanEntry.Kind.REFUSED, run.entries.single { it.request == "2103" }.kind)
    }

    @Test fun fiveFrameCloneStillReportsLengthAndFirstBytes() {
        val run = scan(FakeElm.Profile.FIVE_FRAME_CLONE)
        val found = run.entries.found()
        assertEquals(setOf("2101", "2102", "1A90"), found.keys)
        val long = found.getValue("2101")
        assertEquals(42, long.declared)
        assertEquals(34, long.data.size)
        assertFalse(long.complete)
        assertEquals(listOf(0x61, 0x01), long.data.take(2))
        assertTrue(found.getValue("2102").complete)
        assertTrue(found.getValue("1A90").complete)
        // After the first short reply it switches to blocks of four, and switches back at the end.
        assertTrue(run.scanner.shortBlocks)
        val sent = run.session.log.map { it.command }
        assertTrue(sent.indexOf("ATFCSD300400") > sent.indexOf("2101"))
        assertEquals("ATFCSM0", sent.last())
    }

    @Test fun resumeSkipsWhatIsAlreadyDone() {
        val done = Scanner.requests.take(200).toSet()
        val run = scan(FakeElm.Profile.GENUINE, done)
        assertEquals(Scanner.requests.drop(200), run.entries.map { it.request })
        assertTrue(run.session.log.none { it.command == "2101" })
    }

    @Test fun onlyReadServicesAreSent() {
        val run = scan(FakeElm.Profile.FIVE_FRAME_CLONE)
        val services = run.session.log.map { it.command }.filterNot { it.startsWith("AT") }.map { it.take(2) }.toSet()
        assertEquals(setOf("01", "21", "1A"), services)
    }

    @Test fun realCloneReplyIsAssembledFromTheFramesThatArrived() {
        // 21 03 from the car on 2026-12-12: 75 bytes declared, five frames delivered.
        val entry = Scanner.assemble("2103", listOf(
            "7E8 10 4B 61 03 FF FF FF FF", "7E8 21 00 01 00 01 01 00 00", "7E8 22 00 00 10 00 01 00 10",
            "7E8 23 00 00 00 00 00 01 00", "7E8 24 01 00 01 00 01 00 01",
        ))
        assertEquals(ScanEntry.Kind.FOUND, entry.kind)
        assertEquals(75, entry.declared)
        assertEquals(34, entry.data.size)
    }

    @Test fun pendingThenReplyAndRefusalsAreUnderstood() {
        val waited = Scanner.assemble("1A90", listOf(
            "7E8 03 7F 1A 78 55 55 55 55", "7E8 10 13 5A 90 4D 41 4C 54", "7E8 21 45 53 54 56 49 4E 30", "7E8 22 30 30 30 30 30 31 55",
        ))
        assertTrue(waited.complete)
        assertEquals(19, waited.data.size)
        val refused = Scanner.assemble("2177", listOf("7E8 03 7F 21 12 55 55 55 55"))
        assertEquals(ScanEntry.Kind.REFUSED, refused.kind)
        assertTrue(refused.note, refused.note.contains("0x12"))
    }

    @Test fun csvRoundTrips() {
        val e = ScanEntry("2101", ScanEntry.Kind.FOUND, 40, listOf(0x61, 0x01, 0xFF), "")
        assertEquals(e, ScanEntry.fromCsv(e.toCsv()))
        val r = ScanEntry("2177", ScanEntry.Kind.REFUSED, note = "id not supported (0x12)")
        assertEquals(r, ScanEntry.fromCsv(r.toCsv()))
        assertNull(ScanEntry.fromCsv(ScanEntry.CSV_HEADER))
    }

    @Test fun reportListsFindingsAndGroupsRefusals() {
        val text = Scanner.report(scan(FakeElm.Profile.FIVE_FRAME_CLONE).entries)
        assertTrue(text, text.contains("21 01  42 bytes, first 34 read"))
        assertTrue(text, text.contains("1A 90  19 bytes"))
        assertTrue(text, text.contains("21 03–21 05"))
    }
}
