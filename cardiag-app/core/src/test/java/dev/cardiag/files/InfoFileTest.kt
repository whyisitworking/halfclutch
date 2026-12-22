package dev.cardiag.files

import dev.cardiag.drive.DriveInfo
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInfo
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InfoFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root, "drive.json")
    private val notes get() = InfoFile(file, DriveInfo.serializer())
    private val info = DriveInfo("1234", 1234, lengthMs = 60_000, frames = 9)

    @Test fun whatIsWrittenIsReadBack() {
        notes.write(info)
        assertEquals(info, notes.read())
    }

    /** The bytes are the notes' JSON as they always were: every default written. */
    @Test fun theBytesAreTheStoredJson() {
        notes.write(info)
        assertEquals(storedJson.encodeToString(info), file.readText())
        val scan = ScanInfo(id = "1", car = "abc", startedAtMs = 1, engine = ScanEngine.OFF)
        val scanFile = InfoFile(File(folder.root, "scan.json"), ScanInfo.serializer())
        scanFile.write(scan)
        assertEquals(storedJson.encodeToString(scan), scanFile.file.readText())
    }

    @Test fun noFileIsNoNotes() = assertNull(notes.read())

    /** Damaged notes can be rebuilt from the raw log, so they read as none. */
    @Test fun damagedNotesAreNone() {
        file.writeText("{\"id\":\"1234\",")
        assertNull(notes.read())
        file.writeText("[]")
        assertNull(notes.read())
    }

    /** A later version's field is skipped. */
    @Test fun anUnknownFieldIsSkipped() {
        file.writeText("{\"id\":\"1234\",\"startedAtMs\":1234,\"later\":true}")
        assertEquals(DriveInfo("1234", 1234), notes.read())
    }

    /** Written whole in one step: nothing is left beside it. */
    @Test fun writingLeavesNoTemporaryFile() {
        notes.write(info)
        notes.write(info.copy(frames = 10))
        assertEquals(listOf("drive.json"), folder.root.list()!!.toList())
        assertFalse(File(folder.root, "drive.json.new").exists())
    }

    /** Storage refusing is for the writer to handle: it is thrown, not swallowed. */
    @Test(expected = java.io.IOException::class) fun aWriteThatFailsThrows() {
        InfoFile(File(folder.root, "gone/drive.json"), DriveInfo.serializer()).write(info)
    }
}
