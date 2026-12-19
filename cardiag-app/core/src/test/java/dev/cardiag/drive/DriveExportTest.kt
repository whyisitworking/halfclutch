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
        store.export(id, mapOf("signals.json" to "{}"), out)
        val zip = ZipInputStream(ByteArrayInputStream(out.toByteArray()))
        return generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
    }

    @Test fun holdsEverythingAboutTheDrive() {
        val drive = store.create(1_797_705_265_871, 1011, demo = false)
        drive.frame(0, line, line.size); drive.mark(Mark(5, "you", "button")); drive.motion("7,0,0,9.8,0,0,0,"); drive.close()
        val files = unzip(drive.id)
        assertEquals(setOf("raw.log", "drive.json", "marks.jsonl", "motion.csv", "signals.json"), files.keys)
        assertEquals("# start_epoch_ms=1797705265871 port=usb\n0 t2C080100000000000000\n", files["raw.log"])
        assertTrue("button" in files.getValue("marks.jsonl"))
    }

    /** A pause leaves two pieces and a crash an unfinished one; whoever receives the drive gets one whole log. */
    @Test fun joinsThePiecesIntoOneLog() {
        val first = store.create(1_000, 1011, demo = false).apply { frame(0, line, line.size); close() }
        store.reopen(first.id).apply { frame(5_000, line, line.size); tick(10_000) } // and then the app died
        store.recover()
        val log = unzip(first.id).getValue("raw.log").lines()
        assertEquals(1, log.count { it.startsWith("#") })
        assertEquals(listOf("0", "5000"), log.filter { it.isNotEmpty() && it[0] != '#' }.map { it.substringBefore(' ') })
    }
}
