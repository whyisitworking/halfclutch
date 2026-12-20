package dev.cardiag.drive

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

    private fun unzip(id: String): Map<String, String> {
        val out = ByteArrayOutputStream()
        store.export(id, wanted = { it == 0x2C0 }, extra = mapOf("signals.json" to "{}"), to = out)
        val zip = ZipInputStream(ByteArrayInputStream(out.toByteArray()))
        return generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
    }

    @Test fun holdsEverythingAboutTheDrive() {
        val drive = store.create(1_797_705_265_871, 1011, demo = false)
        drive.frame(0, line, line.size); drive.mark(Mark(5, "you", "button")); drive.motion("7,0,0,9.8,0,0,0,"); drive.close()
        val files = unzip(drive.id)
        assertEquals(setOf("raw.log", "drive.json", "marks.jsonl", "motion.csv", "signals.json"), files.keys)
        assertEquals(listOf("# start_epoch_ms=1797705265871 port=usb", "0 t2C080100000000000000", ""), files.getValue("raw.log").lines().filterNot { it.startsWith("# only") })
        assertTrue("button" in files.getValue("marks.jsonl"))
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

    /** If another tester asks the car for its identity meanwhile, the answer is recorded but never shared. */
    @Test fun leavesOutWhatTheCarDidNotBroadcast() {
        val reply = "t7E8810144902014D414C".toByteArray()
        val drive = store.create(1, 1011, demo = false)
        drive.frame(0, line, line.size); drive.frame(1, reply, reply.size); drive.close()
        val log = unzip(drive.id).getValue("raw.log")
        assertTrue("7E8" !in log.lines().filterNot { it.startsWith("#") }.joinToString())
        assertTrue("says so", "# only" in log)
    }
}
