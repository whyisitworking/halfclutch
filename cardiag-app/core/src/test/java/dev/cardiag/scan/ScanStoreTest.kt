package dev.cardiag.scan

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    private fun info(car: String = "abc", at: Long = 1_000, firstCheck: FirstCheck? = null) =
        ScanInfo("", car, at, ScanEngine.OFF, null, null, 3, firstCheck, listOf("7E0"), 0, ScanStatus.Running)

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
            Answer(Request.of(0x7B8, 0x01, 0)!!, Outcome.NOT_SENT, Answer.REFUSED_BY_BOARD, 0, ByteArray(0), 400),
            Answer(Request.of(0x7C0, 0x01, 0)!!, Outcome.NOT_SENT, null, 0, ByteArray(0), 500),
        )
        given.forEach(w::answer); w.close()
        val back = store.answers(w.id)
        assertEquals(5, back.size)
        given.zip(back).forEach { (a, b) -> same(a, b) }
    }

    /** Before NOT_SENT, a request the board refused was kept as NO_REPLY with code -1: it reads as not sent. */
    @Test fun anOldRowOfARefusedRequestReadsAsNotSent() {
        val w = store.create(info())
        w.close()
        File(tmp.root, "scans/${w.id}/results.csv").appendText("400,7B8,0100,NO_REPLY,-1,0,,\n300,7B0,0100,NO_REPLY,,0,,\n")
        val back = store.answers(w.id)
        assertEquals(Outcome.NOT_SENT, back[0].outcome)
        assertEquals(Answer.REFUSED_BY_BOARD, back[0].code)
        assertEquals(Outcome.NO_REPLY, back[1].outcome)
        assertNull(back[1].code)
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

    /** A scan.json written before its fields were typed reads as it always did, and is written back the same. */
    @Test fun anOldScanJsonStillReads() {
        val dir = File(tmp.root, "scans/1000").apply { mkdirs() }
        fun old(engine: String, firstCheck: String, status: String) = File(dir, "scan.json").writeText(
            """{"id":"1000","car":"abc","startedAtMs":1000,"engine":"$engine","firstCheck":"$firstCheck","modules":["7E0"],"asked":4,"status":"$status","notes":[]}""",
        )
        old("off", "passed", "paused: moving")
        store.list().single().let {
            assertEquals(ScanEngine.OFF, it.engine); assertEquals(FirstCheck.Passed, it.firstCheck); assertEquals(ScanStatus.Paused(PauseWhy.MOVING), it.status)
        }
        old("running", "failed: bus disturbed", "done")
        store.list().single().let {
            assertEquals(ScanEngine.RUNNING, it.engine); assertEquals(FirstCheck.Failed(CheckFail.BUS_DISTURBED), it.firstCheck); assertEquals(ScanStatus.Done, it.status)
        }
        old("off", "not needed", "paused: paused")
        assertEquals(FirstCheck.NotNeeded to ScanStatus.Paused(PauseWhy.USER), store.list().single().let { it.firstCheck to it.status })
        old("off", "failed: something new", "paused: something new")
        assertEquals(FirstCheck.Failed(null) to ScanStatus.Paused(null), store.list().single().let { it.firstCheck to it.status })
        old("running", "passed", "running")
        assertEquals(ScanStatus.Running, store.list().single().status)
        // written back in the same words
        store.reopen("1000").apply { info { it.copy(status = ScanStatus.Paused(PauseWhy.SPEED_UNKNOWN), firstCheck = FirstCheck.Failed(CheckFail.NO_REPLY)) } }.close()
        val text = File(dir, "scan.json").readText()
        for (word in listOf("\"engine\":\"running\"", "\"status\":\"paused: speed unknown\"", "\"firstCheck\":\"failed: no reply\"")) assertTrue(text, word in text)
    }

    @Test fun listsPerCar() {
        store.create(info("a", 1, FirstCheck.Failed(null))).close()
        store.create(info("b", 2, FirstCheck.Passed)).close()
        assertEquals(FirstCheck.Failed(null), store.list("a").single().firstCheck); assertTrue(store.list("c").isEmpty())
        assertEquals(listOf("b"), store.list("b").map { it.car })
        assertEquals(2, store.list().size)
    }

    @Test fun infoUpdatesAreKept() {
        val w = store.create(info()); w.info { it.copy(asked = 9, status = ScanStatus.Done) }; w.close()
        assertEquals(9, store.list().single().asked)
        assertEquals(ScanStatus.Done, store.list().single().status)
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

    @Test fun twoDrivesInARowOffByFaultTurnAskingOffForTheCar() {
        store.driveAsked("a", offByFault = true)
        assertFalse(store.askingOff("a"))
        store.driveAsked("a", offByFault = false) // a drive still asking at its end starts the count again
        store.driveAsked("a", offByFault = true)
        assertFalse(store.askingOff("a"))
        store.driveAsked("a", offByFault = true)
        assertTrue(store.askingOff("a"))
        assertTrue("kept", ScanStore(File(tmp.root, "scans")).askingOff("a"))
        // a scan's first check passing turns it on again, and the count starts again
        store.setAskingOff("a", false)
        store.driveAsked("a", offByFault = true)
        assertFalse(store.askingOff("a"))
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

    @Test fun knownVinsAreTheOnesFoundInEachScanWithoutRepeats() {
        val vin = "ABCDEFGH123456789".toByteArray()
        val vinAnswer = Answer(Request.of(0x7E0, 9, 2)!!, Outcome.ANSWERED, null, 20, byteArrayOf(0x49, 2, 1) + vin, 100L, 0x7E8)
        for (car in listOf("a", "b")) store.create(info(car = car)).apply { answer(vinAnswer); close() }
        store.create(info(car = "c")).apply { answer(answer(1)); close() }
        assertEquals(listOf("ABCDEFGH123456789"), store.knownVins().map { String(it) })
    }

    @Test fun aScansVinIsKeptOnceDoneAndNotInTheShare() {
        val vin = "ABCDEFGH123456789".toByteArray()
        val w = store.create(info())
        w.answer(Answer(Request.of(0x7E0, 9, 2)!!, Outcome.ANSWERED, null, 20, byteArrayOf(0x49, 2, 1) + vin, 100L, 0x7E8))
        w.info { it.copy(status = ScanStatus.Done) }; w.close()
        assertEquals(listOf("ABCDEFGH123456789"), store.knownVins().map { String(it) })
        val cache = File(tmp.root, "scans").walkTopDown().single { it.name == "vin.txt" }
        assertEquals("ABCDEFGH123456789", cache.readText().trim())
        assertTrue("never shared", ZipInputStream(ByteArrayOutputStream().also { store.export(w.id, it) }.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry }.none { it.name == "vin.txt" } })
        cache.writeText("none\n") // what is kept is believed while the scan stays done
        assertTrue(store.knownVins().isEmpty())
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
        // what is on storage so far: a scan being written cannot be exported
        fun raw(): String = String(ByteArrayOutputStream().also { ScanFolder(File(tmp.root, "scans/${w.id}")).copyRaw(it) }.toByteArray())
        assertFalse(raw().contains("AAA"))
        wall = 5_000
        w.frame(3, "BBB".toByteArray())
        assertTrue(raw().contains("AAA") && raw().contains("BBB"))
    }

    /** A scan being written is never shared: what it holds may change, and a VIN may come after the mask was decided. */
    @Test fun aScanBeingWrittenIsNotExported() {
        val w = store.create(info())
        w.answer(answer(1))
        try { store.export(w.id, ByteArrayOutputStream()); org.junit.Assert.fail() } catch (_: ScanInUseException) {}
        w.close()
        assertTrue(ByteArrayOutputStream().also { store.export(w.id, it) }.size() > 0)
        val again = ScanStore(File(tmp.root, "scans")).reopen(w.id)
        try { store.export(w.id, ByteArrayOutputStream()); org.junit.Assert.fail("another store on the same folder knows") } catch (_: ScanInUseException) {}
        again.close()
    }

    /** Continue pressed while the scan is being shared: the reopen is refused until the copy is whole, so nothing is appended to it. */
    @Test fun exportAndReopenAtOnce() {
        val w = store.create(info())
        for (i in 0 until 50) w.answer(answer(i))
        w.close()
        val writing = java.util.concurrent.CountDownLatch(1)
        val goOn = java.util.concurrent.CountDownLatch(1)
        val slow = object : ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (writing.count > 0) { writing.countDown(); goOn.await() }
                super.write(b, off, len)
            }
        }
        val export = Thread { store.export(w.id, slow) }.apply { start() }
        writing.await()
        try { store.reopen(w.id); org.junit.Assert.fail() } catch (_: ScanInUseException) {}
        try { store.setAside(w.id, 10); org.junit.Assert.fail() } catch (_: ScanInUseException) {}
        goOn.countDown()
        export.join()
        val rows = ZipInputStream(slow.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name == "results.csv" }; String(zip.readBytes()).lines().count { it.isNotBlank() }
        }
        assertEquals(File(tmp.root, "scans/${w.id}/results.csv").readLines().count { it.isNotBlank() }, rows)
        // once the copy is whole, the scan goes on
        store.reopen(w.id).use { it.answer(answer(50)) }
        assertEquals(51, store.answers(w.id).size)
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

    private val vinText = "ABCDEFGH123456789"
    private fun hexOf(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
    private val vinReply = byteArrayOf(0x49, 0x02, 0x01) + vinText.toByteArray()

    private fun zipOf(id: String): Map<String, ByteArray> {
        val out = ByteArrayOutputStream(); store.export(id, out)
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(out.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry }.forEach { files[it.name] = z.readBytes() } }
        return files
    }

    private fun frames(w: ScanWriter, t: Long) {
        w.frame(t, ("t7E88" + "1014" + hexOf(vinReply.copyOfRange(0, 6))).toByteArray())
        w.frame(t + 1, ("t7E88" + "21" + hexOf(vinReply.copyOfRange(6, 13))).toByteArray())
        w.frame(t + 2, ("t7E88" + "22" + hexOf(vinReply.copyOfRange(13, 20))).toByteArray())
    }

    private val f190 = byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte())
    private fun f190Frames(w: ScanWriter, t: Long, reply: ByteArray, id: String = "7D9") {
        w.frame(t, ("t${id}8" + "1014" + hexOf(reply.copyOfRange(0, 6))).toByteArray())
        w.frame(t + 1, ("t${id}8" + "21" + hexOf(reply.copyOfRange(6, 13))).toByteArray())
        w.frame(t + 2, ("t${id}8" + "22" + hexOf(reply.copyOfRange(13, 20))).toByteArray())
    }

    /** D52's sweep asks 22 F190 at every id: a UDS module's reply is a VIN like 09 02's. */
    @Test fun aVinOnlyInA22F190ReplyIsMasked() {
        val reply = f190 + vinText.toByteArray()
        val w = store.create(info())
        w.answer(answer(1))
        w.answer(Answer(Request.of(0x7D1, 0x22, 0xF1, 0x90)!!, Outcome.ANSWERED, null, 20, reply, 5, 0x7D9))
        f190Frames(w, 7, reply); w.close()
        val files = zipOf(w.id)
        for ((name, bytes) in files) assertFalse(name, String(bytes).contains(hexOf(vinText.toByteArray()).substring(0, 12)))
        assertTrue(String(files["results.csv"]!!).contains("62F190" + "58".repeat(17)))
    }

    /** Two modules give two different VINs (09 02 and a 22 F190 elsewhere): the share masks both, in every file. */
    @Test fun aSecondDifferentVinFromA22F190ReplyIsMaskedToo() {
        val other = "ZYXWVUTS987654321".toByteArray()
        val reply = f190 + other
        val w = store.create(info())
        w.answer(vinAnswer())
        w.answer(Answer(Request.of(0x7D1, 0x22, 0xF1, 0x90)!!, Outcome.ANSWERED, null, 20, reply, 5, 0x7D9))
        frames(w, 7); f190Frames(w, 20, reply); w.close()
        for ((name, bytes) in zipOf(w.id)) {
            val text = String(bytes)
            assertFalse(name, text.contains(hexOf(vinText.toByteArray()).substring(0, 12)))
            assertFalse(name, text.contains(hexOf(other).substring(0, 12)) || text.contains(hexOf(other.copyOfRange(3, 10))))
        }
    }

    /** The second VIN only in the raw log (its row was set aside or lost): masked too. */
    @Test fun aSecondVinOnlyInTheRawLogIsMasked() {
        val other = "ZYXWVUTS987654321".toByteArray()
        val w = store.create(info())
        w.answer(vinAnswer())
        f190Frames(w, 20, f190 + other); w.close()
        val raw = String(zipOf(w.id)["raw.log"]!!)
        assertFalse(raw, raw.contains(hexOf(other.copyOfRange(3, 10))))
    }

    @Test fun aVinAnswerAfterADamagedRowIsStillFound() {
        val w = store.create(info())
        w.answer(answer(1)); w.close()
        File(tmp.root, "scans/${w.id}/results.csv").appendText("this row is damaged\n")
        val again = store.reopen(w.id)
        again.answer(Answer(Request.of(0x7E0, 0x09, 0x02)!!, Outcome.ANSWERED, null, 20, vinReply, 5, 0x7E8)); again.close()
        val csv = String(zipOf(w.id)["results.csv"]!!)
        assertFalse(csv, csv.contains(hexOf(vinText.toByteArray())))
        assertTrue(csv, csv.contains("58585858585858"))
    }

    @Test fun aVinHeldOnlyInTheAsideFileIsMasked() {
        val w = store.create(info())
        w.answer(answer(1))
        w.answer(Answer(Request.of(0x7E0, 0x09, 0x02)!!, Outcome.ANSWERED, null, 20, vinReply, 5, 0x7E8))
        frames(w, 7); w.close()
        store.setAside(w.id, 1)
        val files = zipOf(w.id)
        for ((name, bytes) in files) assertFalse(name, String(bytes).contains(hexOf(vinText.toByteArray()).substring(0, 12)))
        assertTrue(files.keys.toString(), "results-set-aside.csv" in files)
    }

    @Test fun aVinOnlyInTheRawLogIsMasked() {
        val w = store.create(info())
        w.answer(answer(1)); frames(w, 7); w.close()
        val raw = String(zipOf(w.id)["raw.log"]!!)
        assertFalse(raw, raw.contains(hexOf(vinText.toByteArray()).substring(0, 12)))
        assertTrue(raw, raw.contains("22" + "58".repeat(7)))
    }

    @Test fun withoutAVinTheFilesAreByteForByteTheStoredOnes() {
        val w = store.create(info())
        w.answer(answer(1)); w.frame(5, "t1238AABBCCDDEEFF00".toByteArray()); w.frame(6, "T18DAF11081014AABBCCDDEE".toByteArray()); w.close()
        val files = zipOf(w.id)
        val dir = File(tmp.root, "scans/${w.id}")
        assertArrayEquals(File(dir, "results.csv").readBytes(), files["results.csv"])
        assertArrayEquals(File(dir, "scan.json").readBytes(), files["scan.json"])
        assertEquals("# start_epoch_ms=1000 port=usb\n5 t1238AABBCCDDEEFF00\n6 T18DAF11081014AABBCCDDEE\n", String(files["raw.log"]!!))
    }

    @Test fun aHugeRawLogIsMaskedWithoutHoldingIt() {
        val w = store.create(info())
        for (i in 0 until 300_000) w.frame(i.toLong(), "t1238${"%016X".format(i.toLong() * 7919)}".toByteArray())
        frames(w, 300_001); w.close()
        System.gc()
        val rt = Runtime.getRuntime()
        val before = rt.totalMemory() - rt.freeMemory()
        var peak = 0L
        val sink = ByteArrayOutputStream()
        val sampling = object : java.io.OutputStream() {
            var calls = 0
            override fun write(b: Int) = sink.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) {
                sink.write(b, off, len)
                if (++calls % 500 == 0) { System.gc(); peak = maxOf(peak, rt.totalMemory() - rt.freeMemory() - before - sink.size()) }
            }
        }
        store.export(w.id, sampling)
        val raw = ZipInputStream(sink.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == "raw.log" }.let { String(z.readBytes()) } }
        assertFalse(raw.contains(hexOf(vinText.toByteArray()).substring(0, 12)))
        assertTrue(raw.contains("22" + "58".repeat(7)))
        assertEquals(300_005, raw.lines().size) // header, 300,000 frames, 3 reply frames, and the empty piece after the last newline
        assertTrue("memory grew by ${peak / 1_000_000} MB", peak < 24_000_000)
    }

    private fun cutRowScan(): String {
        val w = store.create(info())
        w.answer(answer(1)); frames(w, 7); w.close()
        // a crash in the middle of the VIN answer: seven fields, no newline
        File(tmp.root, "scans/${w.id}/results.csv").appendText("10,7E0,0902,ANSWERED,,20," + hexOf(vinReply.copyOfRange(0, 12)))
        return w.id
    }

    @Test fun aHalfWrittenVinRowAtTheEndOfResultsIsMasked() {
        val id = cutRowScan()
        val csv = String(zipOf(id)["results.csv"]!!)
        assertFalse(csv, csv.contains("4142434445"))
        assertTrue(csv, csv.contains("490201" + "58".repeat(9)))
    }

    @Test fun aHalfWrittenVinRowInTheAsideFileIsMasked() {
        val id = cutRowScan()
        store.setAside(id, 1)
        val files = zipOf(id)
        assertTrue(files.keys.toString(), "results-set-aside.csv" in files)
        val aside = String(files["results-set-aside.csv"]!!)
        assertFalse(aside, aside.contains("4142434445"))
        assertTrue(aside, aside.contains("490201" + "58".repeat(9)))
    }

    private fun vinAnswer() = Answer(Request.of(0x7E0, 0x09, 0x02)!!, Outcome.ANSWERED, null, 20, vinReply, 5, 0x7E8)
    private fun cacheOf(id: String) = File(tmp.root, "scans/$id/vin.txt")

    /** A share asks for the known VINs while a paused scan is continued: what it finds then is not kept for later. */
    @Test fun aScanBeingWrittenAgainHasNoVinKept() {
        val w = store.create(info()); w.answer(answer(1)); w.info { it.copy(status = ScanStatus.Paused(PauseWhy.MOVING)) }; w.close()
        assertTrue(store.knownVins().isEmpty())
        assertEquals("none", cacheOf(w.id).readText().trim())
        val again = store.reopen(w.id)
        assertTrue(store.knownVins().isEmpty()) // the scan.json still says paused
        assertFalse("nothing kept while it is written", cacheOf(w.id).exists())
        again.answer(vinAnswer()); again.info { it.copy(status = ScanStatus.Done) }; again.close()
        assertEquals(listOf(vinText), store.knownVins().map { String(it) })
    }

    /** The scan is settled before its writer closes: a VIN still in the raw log's buffer is not kept as "none". */
    @Test fun aSettledScanStillOpenHasNoVinKept() {
        val w = store.create(info())
        w.answer(answer(1)); frames(w, 7)
        w.info { it.copy(status = ScanStatus.Done) }
        store.knownVins()
        assertFalse(cacheOf(w.id).exists())
        w.close()
        assertEquals(listOf(vinText), store.knownVins().map { String(it) })
        assertEquals(vinText, cacheOf(w.id).readText().trim())
    }

    /** A writer closed after its scan was settled lets go of anything kept from before. */
    @Test fun closingAWriterDropsWhatWasKept() {
        val w = store.create(info()); w.answer(answer(1)); w.info { it.copy(status = ScanStatus.Done) }; w.close()
        store.knownVins()
        val again = store.reopen(w.id)
        cacheOf(w.id).writeText("none") // kept by something that raced the reopen
        again.answer(vinAnswer()); again.close()
        assertEquals(listOf(vinText), store.knownVins().map { String(it) })
    }

    @Test fun onlyAWholeVinOrNoneIsBelieved() {
        val w = store.create(info()); w.answer(vinAnswer()); w.info { it.copy(status = ScanStatus.Done) }; w.close()
        for (bad in listOf("ABCDEFGH12345678", "abcdefgh123456789", "ABCDEFGH12345678O", "", "nothing")) {
            cacheOf(w.id).writeText(bad)
            assertEquals(bad, listOf(vinText), store.knownVins().map { String(it) })
            assertEquals(vinText, cacheOf(w.id).readText().trim())
        }
        cacheOf(w.id).writeText("ZZZZZZZZZ11111111\n")
        assertEquals(listOf("ZZZZZZZZZ11111111"), store.knownVins().map { String(it) })
    }

    /** A writer left open (a killed app) and closed late does not end the claim of the newer writer. */
    @Test fun aStaleWriterClosingLateDoesNotFreeTheScan() {
        val stale = store.create(info()); stale.answer(answer(1))
        val again = store.reopen(stale.id)
        stale.close()
        try { store.export(stale.id, ByteArrayOutputStream()); org.junit.Assert.fail() } catch (_: ScanInUseException) {}
        again.close()
        assertTrue(ByteArrayOutputStream().also { store.export(stale.id, it) }.size() > 0)
    }

    /** Rows being set aside are never shared half moved. */
    @Test fun aScanBeingSetAsideIsNotExported() {
        val w = store.create(info()); for (i in 0 until 5) w.answer(answer(i)); w.close()
        var tried = false
        store.whileSettingAside = {
            tried = true
            try { store.export(w.id, ByteArrayOutputStream()); org.junit.Assert.fail() } catch (_: ScanInUseException) {}
        }
        assertEquals(2, store.setAside(w.id, 3))
        assertTrue(tried)
        store.whileSettingAside = {}
        assertTrue(ByteArrayOutputStream().also { store.export(w.id, it) }.size() > 0)
        store.reopen(w.id).close() // and it can be written again
    }

    @Test fun aCreateThatFailsLetsGoOfItsClaim() {
        store.whileCreating = { throw IllegalStateException("boom") }
        val e = runCatching { store.create(info(at = 5_000)) }.exceptionOrNull()
        assertTrue("$e", e is IllegalStateException)
        store.whileCreating = {}
        assertFalse(File(tmp.root, "scans/5000").exists())
        // the same folder again, made by hand: no claim is left on it
        File(tmp.root, "scans/5000").mkdirs()
        assertTrue(ByteArrayOutputStream().also { store.export("5000", it) }.size() > 0)
    }
}
