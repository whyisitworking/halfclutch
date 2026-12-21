package dev.cardiag.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class StoredFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun newFolderIsNamedForTheTimeThenNumbered() {
        val root = folder.root
        assertEquals("1234", newFolder(root, 1234, "drive"))
        assertEquals("1234-2", newFolder(root, 1234, "drive"))
        assertEquals("1234-3", newFolder(root, 1234, "drive"))
        assertEquals("99", newFolder(root, 99, "drive"))
        assertTrue(root.resolve("1234-3").isDirectory)
    }

    @Test fun decimalsAreWrittenAsToStringWould() {
        val scratch = ByteArray(20)
        for (v in listOf(0L, 7L, 10L, 1_234_567L, Long.MAX_VALUE)) {
            val out = ByteArrayOutputStream()
            out.writeDecimal(v, scratch)
            assertEquals(v.toString(), out.toString(Charsets.US_ASCII))
        }
    }
}
