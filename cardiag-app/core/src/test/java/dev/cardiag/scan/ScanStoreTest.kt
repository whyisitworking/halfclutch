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

    @Test fun aRowThatDoesNotRebuildIsSkipped() {
        val w = store.create(info()); w.answer(answer(1)); w.close()
        File(tmp.root, "scans/${w.id}/results.csv").appendText("1,7A0,22,BOGUS,,0,,\n1,7FF,22,ANSWERED,,0,,\n")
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
}
