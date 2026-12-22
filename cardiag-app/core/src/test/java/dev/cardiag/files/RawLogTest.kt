package dev.cardiag.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class RawLogTest {
    @get:Rule val folder = TemporaryFolder()
    private val header = Canlog.header(1234, "usb")

    private fun text(part: File) = ByteArrayOutputStream().also { out -> readRawPart(part) { c, n -> out.write(c, 0, n) } }.toString(Charsets.US_ASCII)

    @Test fun nothingIsOpenedUntilTheFirstMessage() {
        val log = RawLog(folder.root, header)
        log.flush()
        log.close()
        assertTrue(rawParts(folder.root).isEmpty())
    }

    @Test fun aPartIsTheHeaderThenALinePerMessage() {
        val log = RawLog(folder.root, header)
        log.write(5, "t1230".toByteArray(), 5)
        log.write(17, "t12381122xx".toByteArray(), 9)
        log.close()
        assertEquals(listOf("raw-0.log.gz"), rawParts(folder.root).map { it.name })
        assertEquals("# start_epoch_ms=1234 port=usb\n5 t1230\n17 t12381122\n", text(rawParts(folder.root).single()))
    }

    /** What was flushed can be read whole, though the part never got its ending (the app killed). */
    @Test fun aFlushedPartIsReadableBeforeItIsClosed() {
        val log = RawLog(folder.root, header)
        log.write(5, "t1230".toByteArray(), 5)
        log.flush()
        assertEquals("# start_epoch_ms=1234 port=usb\n5 t1230\n", text(rawParts(folder.root).single()))
        log.close()
    }

    /** After a close (a pause, or the phone nearly full) the next message begins the next part, never appending to the last. */
    @Test fun aMessageAfterACloseBeginsTheNextPart() {
        val log = RawLog(folder.root, header)
        log.write(5, "t1230".toByteArray(), 5)
        log.close()
        log.write(9, "t1240".toByteArray(), 5)
        log.close()
        val parts = rawParts(folder.root)
        assertEquals(listOf("raw-0.log.gz", "raw-1.log.gz"), parts.map { it.name })
        assertEquals("# start_epoch_ms=1234 port=usb\n9 t1240\n", text(parts[1]))
    }

    @Test fun closingTwiceIsNothing() {
        val log = RawLog(folder.root, header)
        log.write(5, "t1230".toByteArray(), 5)
        log.close()
        log.close()
        assertEquals(1, rawParts(folder.root).size)
    }
}
