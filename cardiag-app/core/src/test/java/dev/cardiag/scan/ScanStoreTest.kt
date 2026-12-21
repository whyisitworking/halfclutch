package dev.cardiag.scan

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipInputStream

class ScanStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { ScanStore(File(tmp.root, "scans")) }

    private fun info(car: String = "abc", at: Long = 1_000, firstCheck: String? = null) =
        ScanInfo("", car, at, "off", null, null, 3, firstCheck, listOf("7E0"), 0, "running")

    private fun answer(i: Int) = Answer(Request.of(0x7A0, 0x22, i shr 8, i and 0xFF)!!, Outcome.ANSWERED, null, 3, byteArrayOf(0x62, 1, i.toByte()), 100L + i, 0x7A8)

    private fun same(a: Answer, b: Answer) {
        assertEquals(a.request.slcan(), b.request.slcan()); assertEquals(a.outcome, b.outcome); assertEquals(a.code, b.code)
        assertEquals(a.declared, b.declared); assertArrayEquals(a.bytes, b.bytes); assertEquals(a.atMs, b.atMs); assertEquals(a.from, b.from)
    }

    @Test fun answersComeBackEqual() {
        val w = store.create(info())
        val given = listOf(
            answer(1),
            Answer(Request.of(0x7A0, 0x22, 0, 2)!!, Outcome.REFUSED, 0x11, 3, byteArrayOf(0x7F, 0x22, 0x11), 200, 0x7A8),
            Answer(Request.of(0x7B0, 0x01, 0)!!, Outcome.NO_REPLY, null, 0, ByteArray(0), 300),
        )
        given.forEach(w::answer); w.close()
        val back = store.answers(w.id)
        assertEquals(3, back.size)
        given.zip(back).forEach { (a, b) -> same(a, b) }
    }

    @Test fun aCrashMidRowDropsThatRowAndResumeHasNoDuplicate() {
        val n = 40
        val w = store.create(info())
        for (i in 0 until n) w.answer(answer(i))
        // no close: the app was killed; the last row is cut mid-way
        val csv = File(tmp.root, "scans/${w.id}/results.csv")
        RandomAccessFile(csv, "rw").use { it.setLength(it.length() - 7) }
        assertEquals(n - 1, store.answers(w.id).size)
        val again = store.reopen(w.id)
        for (i in n - 1 until 2 * n) again.answer(answer(i))
        again.close()
        val back = store.answers(w.id)
        assertEquals(2 * n, back.size)
        back.forEachIndexed { i, a -> same(answer(i), a) }
    }

    @Test fun aRowThatDoesNotRebuildEndsTheList() {
        val w = store.create(info()); w.answer(answer(1)); w.close()
        File(tmp.root, "scans/${w.id}/results.csv").appendText("1,7A0,22,BOGUS,,0,,\n" + String(ScanFolder.rowOf(answer(2))))
        assertEquals(1, store.answers(w.id).size)
    }

    @Test fun firstCheckPassedPerCar() {
        store.create(info("a", 1, "failed: nothing")).close()
        store.create(info("b", 2, "passed")).close()
        assertFalse(store.firstCheckPassed("a")); assertTrue(store.firstCheckPassed("b")); assertFalse(store.firstCheckPassed("c"))
        assertEquals(listOf("b"), store.list("b").map { it.car })
        assertEquals(2, store.list().size)
    }

    @Test fun infoUpdatesAreKept() {
        val w = store.create(info()); w.info { it.copy(asked = 9, status = "done") }; w.close()
        assertEquals(9, store.list().single().asked)
        assertEquals("done", store.list().single().status)
    }

    @Test fun sameStartTimeGetsAnotherFolder() {
        val a = store.create(info()); val b = store.create(info())
        assertTrue(a.id != b.id); assertEquals(2, store.list().size)
    }

    @Test fun askingOffIsKeptPerCarAndIsNotAScan() {
        store.create(info("a")).close()
        assertFalse(store.askingOff("a"))
        store.setAskingOff("a", true)
        assertTrue(store.askingOff("a")); assertFalse(store.askingOff("b"))
        assertEquals(1, ScanStore(File(tmp.root, "scans")).list().size)
        store.setAskingOff("a", false); assertFalse(store.askingOff("a"))
    }

    @Test fun exportHoldsEverythingAndSurvivesACutRawLog() {
        val w = store.create(info())
        w.frame(5, "t1238AABBCCDDEEFF00".toByteArray()); w.answer(answer(1)); w.close()
        val out = ByteArrayOutputStream(); store.export(w.id, out)
        val names = mutableMapOf<String, String>()
        ZipInputStream(out.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry }.forEach { names[it.name] = String(z.readBytes()) } }
        assertEquals(setOf("scan.json", "results.csv", "raw.log"), names.keys)
        assertTrue(names["raw.log"]!!.contains("5 t1238AABBCCDDEEFF00"))
    }

    private val verna = (1..17).map { 0x100 + it * 8 }.toSet()

    @Test fun theSameCarWithOneIdMissingOrExtraIsTheSameKey() {
        val key = store.carFor(verna)
        assertEquals(key, store.carFor(verna - 0x108))
        assertEquals(key, store.carFor(verna + 0x18FEF100))
        assertEquals(key, ScanStore(File(tmp.root, "scans")).carFor(verna))
    }

    @Test fun aDifferentSetIsAnotherCarAndKeepsItsOwnFlag() {
        val a = store.carFor(verna)
        val b = store.carFor((1..12).map { 0x400 + it }.toSet())
        assertTrue(a != b)
        store.setAskingOff(a, true)
        assertTrue(store.askingOff(a)); assertFalse(store.askingOff(b))
        assertEquals(a, store.carFor(verna)) // the flag did not lose the ids
    }

    @Test fun flushesByTheWallClockWhateverTheMessageTimes() {
        var wall = 0L
        val s = ScanStore(File(tmp.root, "scans"), { wall })
        val w = s.create(info())
        w.frame(99_999_999, "AAA".toByteArray())
        fun raw(): String = ByteArrayOutputStream().also { s.export(w.id, it) }.toByteArray().let { z ->
            ZipInputStream(z.inputStream()).use { zip -> generateSequence { zip.nextEntry }.first { it.name == "raw.log" }.let { String(zip.readBytes()) } }
        }
        assertFalse(raw().contains("AAA"))
        wall = 5_000
        w.frame(3, "BBB".toByteArray())
        assertTrue(raw().contains("AAA") && raw().contains("BBB"))
    }

    @Test fun aFailedWriterStopsAndReopenCutsTheFragment() {
        val dir = File(tmp.root, "scans")
        var fail = false
        val w = ScanStore(dir).create(info()).id.let { id ->
            ScanWriter(ScanFolder(File(dir, id)), ScanStore(dir).list().single(), { 0 }) {
                object : java.io.FileOutputStream(File(dir, "$id/results.csv"), true) {
                    override fun write(b: ByteArray) { if (fail) { super.write(b, 0, b.size / 2); throw java.io.IOException("full") } else super.write(b) }
                }
            }
        }
        w.answer(answer(1))
        fail = true
        try { w.answer(answer(2)); org.junit.Assert.fail() } catch (_: java.io.IOException) {}
        fail = false
        try { w.answer(answer(3)); org.junit.Assert.fail() } catch (e: java.io.IOException) { assertTrue(e.message!!.contains("failed")) }
        w.close()
        val s = ScanStore(dir)
        assertEquals(1, s.answers(w.id).size)
        val again = s.reopen(w.id); again.answer(answer(2)); again.close()
        assertEquals(listOf(1, 2), s.answers(w.id).map { it.request.payload[2].toInt() * 0 + it.bytes[2].toInt() })
    }

    @Test fun rowsSetAsideAreKeptByteForByte() {
        val w = store.create(info())
        for (i in 0 until 5) w.answer(answer(i))
        w.close()
        val csv = File(tmp.root, "scans/${w.id}/results.csv")
        csv.appendText("not,a,row\n123,7A0,2201")
        val before = csv.readBytes()
        val header = before.indexOf('\n'.code.toByte()) + 1
        val rows = String(before, Charsets.US_ASCII).split('\n')
        assertEquals(4, store.setAside(w.id, 3))
        val kept = rows.take(4).joinToString("\n") + "\n"
        assertEquals(kept, csv.readText())
        val aside = File(tmp.root, "scans/${w.id}/results-set-aside.csv").readText()
        assertEquals(rows[0] + "\n" + String(before, kept.length, before.size - kept.length, Charsets.US_ASCII) + "\n", aside)
        assertTrue(header > 0)
        assertEquals(3, store.answers(w.id).size)
        // a second time appends, under the one header
        val again = store.reopen(w.id); again.answer(answer(9)); again.close()
        assertEquals(1, store.setAside(w.id, 3))
        val lines = File(tmp.root, "scans/${w.id}/results-set-aside.csv").readLines()
        assertEquals(1, lines.count { it == ScanFolder.HEADER })
        assertEquals(6, lines.size)
    }

    @Test fun theCutNeverFallsInsideABadRow() {
        val w = store.create(info())
        for (i in 0 until 2) w.answer(answer(i))
        w.close()
        val csv = File(tmp.root, "scans/${w.id}/results.csv")
        csv.appendText("bad row\n")
        val more = store.reopen(w.id); more.answer(answer(2)); more.close()
        assertEquals("keeps only the two that rebuild", 2, store.setAside(w.id, 5))
        assertEquals(2, store.answers(w.id).size)
        assertEquals(3, csv.readLines().size)
    }

    @Test fun anExportHasTheRowsSetAside() {
        val w = store.create(info())
        for (i in 0 until 3) w.answer(answer(i))
        w.close()
        store.setAside(w.id, 1)
        val names = ZipInputStream(ByteArrayOutputStream().also { store.export(w.id, it) }.toByteArray().inputStream()).use { z ->
            generateSequence { z.nextEntry }.map { it.name }.toList()
        }
        assertTrue(names.toString(), "results-set-aside.csv" in names)
    }

    @Test fun exportMasksTheVinInResultsAndRawLogButNotWithoutOne() {
        val vin = "ABCDEFGH123456789".toByteArray()
        fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
        val payload = byteArrayOf(0x49, 0x02, 0x01) + vin
        val w = store.create(info())
        w.answer(Answer(Request.of(0x7E0, 0x09, 0x02)!!, Outcome.ANSWERED, null, 20, payload, 5, 0x7E8))
        w.frame(1, ("t7E88" + "1014" + hex(payload.copyOfRange(0, 6))).toByteArray())
        w.frame(2, ("t7E88" + "21" + hex(payload.copyOfRange(6, 13))).toByteArray())
        w.frame(3, ("t7E88" + "22" + hex(payload.copyOfRange(13, 20))).toByteArray())
        w.close()
        val out = ByteArrayOutputStream(); store.export(w.id, out)
        val files = mutableMapOf<String, String>()
        ZipInputStream(out.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry }.forEach { files[it.name] = String(z.readBytes()) } }
        for ((name, text) in files) {
            assertFalse(name, text.contains("ABCDEFGH") || text.contains(hex(vin).substring(0, 12)) || text.contains("49020141"))
        }
        assertTrue(files["results.csv"]!!.contains("490201" + "58".repeat(17)))
        assertTrue(files["raw.log"]!!.contains("22" + "58".repeat(7)))
    }
}
