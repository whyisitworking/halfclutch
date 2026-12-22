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

    /** A negative time would be written as garbage ("-" is not a digit the loop makes): refused. */
    @Test(expected = IllegalArgumentException::class) fun aNegativeDecimalIsRefused() {
        ByteArrayOutputStream().writeDecimal(-1, ByteArray(20))
    }

    /** A gap in the parts (raw-1 lost) must not make the next part overwrite the last. */
    @Test fun theNextRawPartFollowsTheHighestNumber() {
        val root = folder.root
        root.resolve("raw-0.log.gz").writeText("a")
        root.resolve("raw-2.log.gz").writeText("b")
        newRawPart(root, "#\n".toByteArray()).close()
        assertEquals("b", root.resolve("raw-2.log.gz").readText())
        assertTrue(root.resolve("raw-3.log.gz").exists())
        assertEquals(listOf("raw-0.log.gz", "raw-2.log.gz", "raw-3.log.gz"), rawParts(root).map { it.name })
    }

    @Test fun rawPartsAreInNumberOrder() {
        val root = folder.root
        for (n in listOf(10, 2, 0, 1)) root.resolve("raw-$n.log.gz").writeText("$n")
        assertEquals(listOf(0, 1, 2, 10), rawParts(root).map { it.name.removePrefix("raw-").substringBefore('.').toInt() })
    }
}
