package dev.cardiag.drive

import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.DriveCoach
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class DriveExportTest {
    @get:Rule val folder = TemporaryFolder()
    private val store by lazy { DriveStore(folder.root, "0.1") { Long.MAX_VALUE } }
    private val line = "t2C080100000000000000".toByteArray()

    private fun unzip(id: String, wanted: (Int) -> Boolean = { it == 0x2C0 }, vins: List<ByteArray> = emptyList()): Map<String, String> {
        val out = ByteArrayOutputStream()
        store.export(id, wanted = wanted, extra = mapOf("signals.json" to "{}"), to = out, vins = vins)
        val zip = ZipInputStream(ByteArrayInputStream(out.toByteArray()))
        return generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
    }

    @Test fun holdsEverythingAboutTheDrive() {
        val drive = store.create(1_797_705_265_871, 1011, demo = false)
        drive.frame(0, line, line.size); drive.mark(Mark(5, "you", "button")); drive.motion("7,0,0,9.8,0,0,0,"); drive.close()
        val files = unzip(drive.id)
        assertEquals(setOf("raw.log", "drive.json", "marks.jsonl", "motion.csv", "signals.json"), files.keys)
        assertEquals(listOf("# start_epoch_ms=1797705265871 port=usb", "0 t2C080100000000000000", ""), files.getValue("raw.log").lines().filterNot { it.startsWith("# what the car") })
        assertTrue("button" in files.getValue("marks.jsonl"))
    }

    /** What the coach said goes with the drive, and never holds the car's identity. */
    @Test fun carriesWhatTheCoachSaid() {
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size); drive.close()
        store.saveCoach(drive.id, DriveCoach(CoachSummary(5, 12, "Twelve minutes.", emptyList(), emptyList()), null))
        val coach = unzip(drive.id).getValue("coach.json")
        assertTrue("Twelve minutes." in coach)
        assertTrue(listOf(vin, hex(vin)).none { it in coach })
    }

    /** The driver's voice stays on the phone. */
    @Test fun leavesOutTheSoundOfTheDriversWords() {
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size); drive.mark(Mark(5, "you", "button")); store.saveWords(drive.id, 5, ByteArray(100)); drive.close()
        assertTrue("kept on the phone", store.wordsFile(drive.id, 5).length() == 100L)
        assertTrue(unzip(drive.id).keys.none { "words" in it })
    }

    /** A pause leaves two pieces and a crash an unfinished one; whoever receives the drive gets one whole log. */
    @Test fun joinsThePiecesIntoOneLog() {
        val first = store.create(1_000, 1011, demo = false).apply { frame(0, line, line.size); close() }
        store.reopen(first.id).apply { frame(5_000, line, line.size); tick(10_000) } // and then the app died
        store.recover()
        val log = unzip(first.id).getValue("raw.log").lines()
        assertEquals(1, log.count { "start_epoch_ms" in it })
        assertEquals(listOf("0", "5000"), log.filter { it.isNotEmpty() && it[0] != '#' }.map { it.substringBefore(' ') })
    }

    /** What the car broadcasts, and what was asked of it (D46): requests, replies and flow control, 0x700..0x7FF. */
    private val asked = { id: Int -> dev.cardiag.car.CarCheck.isShared(id) }
    private val vin = "ABCDEFGH123456789"
    private fun hex(s: String) = s.toByteArray().joinToString("") { "%02X".format(it) }
    // a 09 02 reply of 20 bytes: first frame (6 bytes), then two consecutive frames
    private val vinFrames = listOf("t7E88" + "1014" + "490201" + hex(vin.substring(0, 3)), "t7E88" + "21" + hex(vin.substring(3, 10)), "t7E88" + "22" + hex(vin.substring(10, 17)))
    private fun body(log: String) = log.lines().filter { it.isNotEmpty() && it[0] != '#' }

    @Test fun carriesWhatWasAskedAndAnswered() {
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size)
        for ((i, f) in listOf("t7E08020902000000000000", "t7E810144902014D414C", "t7E08300000000000000000", "T18DAF11080102030405060708", "T18FEF10080102030405060708").withIndex()) drive.frame(i + 1L, f.toByteArray(), f.length)
        drive.close()
        val log = body(unzip(drive.id, asked).getValue("raw.log"))
        assertEquals(listOf("0", "1", "2", "3", "5"), log.map { it.substringBefore(' ') })
        assertTrue("long diagnostic ids still stay home", log.none { "T18DA" in it })
    }

    @Test fun theVinInAReplyIsBlankedAndTheLayoutStays() {
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size)
        for ((i, f) in vinFrames.withIndex()) drive.frame(i + 1L, f.toByteArray(), f.length)
        drive.close()
        val log = unzip(drive.id, asked).getValue("raw.log")
        assertTrue(log, hex(vin) !in log.replace("\n", "") && vin !in log)
        val x = body(log).drop(1)
        assertEquals(listOf("1 t7E88" + "1014" + "490201" + "585858", "2 t7E88" + "21" + "58".repeat(7), "3 t7E88" + "22" + "58".repeat(7)), x)
    }

    /** The VIN of a car known from its scans is blanked although this drive never held a whole reply. */
    @Test fun aVinKnownFromAScanIsBlankedInTheDrive() {
        val drive = store.create(1, 1011, demo = false)
        val f = "t7E88" + "21" + hex(vin.substring(3, 10))
        drive.frame(0, f.toByteArray(), f.length); drive.close()
        assertTrue(hex(vin.substring(3, 10)) in unzip(drive.id, asked).getValue("raw.log"))
        val log = unzip(drive.id, asked, listOf(vin.toByteArray())).getValue("raw.log")
        assertTrue(log, "0 t7E88" + "21" + "58".repeat(7) in log)
    }

    @Test fun twoKnownVinsAreBothBlanked() {
        val other = "ZYXWVUTS987654321"
        val drive = store.create(1, 1011, demo = false)
        val a = "t7E88" + "21" + hex(vin.substring(3, 10)); val b = "t7E88" + "22" + hex(other.substring(2, 9))
        drive.frame(0, a.toByteArray(), a.length); drive.frame(1, b.toByteArray(), b.length); drive.close()
        val log = unzip(drive.id, asked, listOf(vin.toByteArray(), other.toByteArray())).getValue("raw.log")
        assertEquals(listOf("0 t7E88" + "21" + "58".repeat(7), "1 t7E88" + "22" + "58".repeat(7)), body(log))
    }

    @Test fun withoutAskingOrAVinTheLogIsAsBefore() {
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size); drive.close()
        val log = unzip(drive.id, asked).getValue("raw.log")
        assertEquals(listOf("0 t2C080100000000000000"), body(log))
        assertTrue("says what it holds", "# what the car broadcasts by itself, and what was asked of it" in log)
    }

    /** If another tester's replies are not wanted, they are left out and the header says what is held. */
    @Test fun leavesOutWhatIsNotWanted() {
        val reply = "t7E8810144902014D414C".toByteArray()
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size); drive.frame(1, reply, reply.size); drive.close()
        val log = unzip(drive.id).getValue("raw.log")
        assertTrue("7E8" !in body(log).joinToString())
        assertTrue("says so", "# what the car broadcasts by itself" in log)
    }

    /** Two cars' VINs in one drive (the adapter was moved), none known from scans: both are blanked. */
    @Test fun everyVinInTheDrivesOwnRepliesIsBlanked() {
        val other = "ZYXWVUTS987654321"
        fun reply(v: String, id: String) = listOf("t$id" + "8" + "1014490201" + hex(v.substring(0, 3)), "t$id" + "8" + "21" + hex(v.substring(3, 10)), "t$id" + "8" + "22" + hex(v.substring(10, 17)))
        val drive = store.create(1, 1011, demo = false)
        for ((i, f) in (reply(vin, "7E8") + reply(other, "7E9")).withIndex()) drive.frame(i.toLong(), f.toByteArray(), f.length)
        drive.close()
        val log = unzip(drive.id, asked).getValue("raw.log")
        assertTrue(log, vin !in log && other !in log && hex(vin.substring(3, 10)) !in log && hex(other.substring(3, 10)) !in log)
        assertEquals(6, body(log).size)
    }

    /** D52: a VIN in a 22 F190 reply, different from the one known from scans, is blanked as well. */
    @Test fun aVinInA22F190ReplyIsBlanked() {
        val other = "ZYXWVUTS987654321"
        val frames = listOf("t7D98" + "1014" + "62F190" + hex(other.substring(0, 3)), "t7D98" + "21" + hex(other.substring(3, 10)), "t7D98" + "22" + hex(other.substring(10, 17)))
        val drive = store.create(1, 1011, demo = false)
        for ((i, f) in frames.withIndex()) drive.frame(i.toLong(), f.toByteArray(), f.length)
        drive.close()
        val log = unzip(drive.id, asked, listOf(vin.toByteArray())).getValue("raw.log")
        assertTrue(log, hex(other.substring(3, 10)) !in log && hex(other.substring(10, 17)) !in log)
        assertEquals(listOf("0 t7D98" + "1014" + "62F190" + "585858", "1 t7D98" + "21" + "58".repeat(7), "2 t7D98" + "22" + "58".repeat(7)), body(log))
    }

    /** Whatever is recorded after the export began is not in it, so that every pass reads the same bytes. */
    @Test fun bytesAppendedWhileExportingAreNotExported() {
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size); drive.tick(5_000)
        var appended = false
        val later = "t2C080100000000000001".toByteArray()
        val out = ByteArrayOutputStream()
        store.export(drive.id, wanted = { if (!appended) { appended = true; drive.frame(9, later, later.size); drive.tick(99_000) }; true }, extra = emptyMap(), to = out)
        val log = ZipInputStream(ByteArrayInputStream(out.toByteArray())).let { z -> generateSequence { z.nextEntry }.first { it.name == "raw.log" }.let { z.readBytes().decodeToString() } }
        assertEquals(listOf("0 t2C080100000000000000"), body(log))
    }

    /** A share that cannot be written fails, and is never taken for a raw log cut short by a crash. */
    @Test fun aFailedWriteIsNotACutLog() {
        val drive = store.create(1, 1011, demo = false)
        val random = java.util.Random(1)
        for (t in 0L until 20_000L) {
            val f = "t2C08" + (0 until 8).joinToString("") { "%02X".format(random.nextInt(256)) }
            drive.frame(t, f.toByteArray(), f.length)
        }
        drive.close()
        // fails once, well inside the raw log, then takes everything again
        var failed = false
        val flaky = object : java.io.OutputStream() {
            var n = 0L
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                n += len
                if (!failed && n > 100_000) { failed = true; throw java.io.IOException("full") }
            }
        }
        try { store.export(drive.id, wanted = { true }, extra = emptyMap(), to = flaky); org.junit.Assert.fail("a share cut short was finished") } catch (_: java.io.IOException) {}
        assertTrue(failed)
    }

    @Test fun theHeaderClaimsBlankingOnlyWhenSomethingWasBlanked() {
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size); drive.close()
        assertTrue("identity" !in unzip(drive.id, asked).getValue("raw.log"))
        assertTrue("identity number is blanked" in unzip(drive.id, asked, listOf(vin.toByteArray())).getValue("raw.log"))
    }
}
