package dev.cardiag.files

import dev.cardiag.asking.LogFrame
import dev.cardiag.board.TimedLine
import dev.cardiag.drive.DriveFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

class CanlogTest {
    @get:Rule val folder = TemporaryFolder()

    /** One of each kind of line a raw log may hold, the last cut off by a crash. */
    private val fixture = listOf(
        "# start_epoch_ms=1797616209055 port=usb",
        "# what the car broadcasts by itself",
        "0 t2C080100000000000000",
        "",
        "15 t7E8803410D2A00000000",
        "007 t31682000000000000000",
        "123456789012345678 T18DAF11080341000000000000",
        "1234567890123456789 t2C080100000000000000",
        "-5 t2C080100000000000000",
        "12t2C080100000000000000",
        " t2C080100000000000000",
        "40 hello",
        "41 t7E",
        "42 T18DA",
        "99 t2C0801000",
    )
    private val log = fixture.joinToString("\n").toByteArray(Charsets.US_ASCII)

    private val messages = listOf(
        TimedLine(0, "t2C080100000000000000"),
        TimedLine(15, "t7E8803410D2A00000000"),
        TimedLine(7, "t31682000000000000000"),
        TimedLine(123_456_789_012_345_678, "T18DAF11080341000000000000"),
        TimedLine(40, "hello"),
        TimedLine(41, "t7E"),
        TimedLine(42, "T18DA"),
    )

    private fun lineOf(text: String) = text.toByteArray(Charsets.US_ASCII)

    @Test fun readKeepsMessagesAndSkipsTheRest() {
        assertEquals(messages, Canlog.read(log.inputStream()))
    }

    @Test fun aCutOffLastLineIsNotRead() {
        assertEquals(listOf(TimedLine(1, "t2C0")), Canlog.read("1 t2C0\n2 t2C08".byteInputStream()))
        assertEquals(emptyList<TimedLine>(), Canlog.read("".byteInputStream()))
    }

    @Test fun timeAndTextOfALine() {
        val row = lineOf("123456789012345678 T18DAF110")
        val at = Canlog.textAt(row, row.size)
        assertEquals(19, at)
        assertEquals(123_456_789_012_345_678, Canlog.timeOf(row, at))
        for (bad in listOf("1234567890123456789 t2C0", "# 1 t2C0", "-5 t2C0", "12t2C0", " t2C0", "12", "")) assertEquals(bad, -1, Canlog.textAt(lineOf(bad), bad.length))
    }

    @Test fun idsOfShortAndLongFrames() {
        fun id(text: String) = Canlog.idAt(lineOf("9 $text"), 2, text.length)
        assertEquals(0x2C0, id("t2C080100000000000000"))
        assertEquals(0x18DAF110, id("T18DAF11080341000000000000"))
        // the id must be followed by at least the length digit
        assertEquals(-1, id("t2C0"))
        assertEquals(0x2C0, id("t2C08"))
        assertEquals(-1, id("T18DAF110"))
        assertEquals(-1, id("t2G080100000000000000"))
        assertEquals(-1, id("x2C080100000000000000"))
    }

    @Test fun theHeaderIsWrittenAndReadBack() {
        val h = Canlog.header(1_797_616_209_055, "usb")
        assertEquals("# start_epoch_ms=1797616209055 port=usb\n", String(h, Charsets.US_ASCII))
        assertEquals(1_797_616_209_055, Canlog.startOf(h, h.size - 1))
        val other = lineOf("# what the car broadcasts by itself")
        assertNull(Canlog.startOf(other, other.size))
        val message = lineOf("0 t2C080100000000000000")
        assertNull(Canlog.startOf(message, message.size))
    }

    @Test fun aWrittenLineIsReadBack() {
        val out = ByteArrayOutputStream()
        val scratch = ByteArray(20)
        out.write(Canlog.header(5, "demo"))
        for (m in messages) {
            val row = lineOf("xx" + m.text + "yy")
            Canlog.write(out, m.tMs, row, 2, m.text.length, scratch)
        }
        assertEquals("# start_epoch_ms=5 port=demo\n" + messages.joinToString("") { "${it.tMs} ${it.text}\n" }, out.toString(Charsets.US_ASCII))
        assertEquals(messages, Canlog.read(out.toByteArray().inputStream()))
    }

    /** A drive's folder, the share's VIN masker and [Canlog.read] take the same lines from one log. */
    @Test fun everyReaderAgrees() {
        val drive = folder.newFolder("drive")
        GZIPOutputStream(File(drive, "raw-0.log.gz").outputStream()).use { it.write(log) }
        val fromFolder = ArrayList<TimedLine>()
        DriveFolder(drive).eachMessage { tMs, row, from, length -> fromFolder += TimedLine(tMs, String(row, from, length, Charsets.US_ASCII)) }
        assertEquals(Canlog.read(log.inputStream()), fromFolder)

        val frame = LogFrame()
        var framed = 0
        for (line in fixture) {
            val row = lineOf(line)
            val at = Canlog.textAt(row, row.size)
            if (!frame.parse(row, row.size)) continue
            framed++
            assertTrue(line, at >= 0)
            val wide = row[at] == 'T'.code.toByte()
            val id = Canlog.idAt(row, at, row.size - at).toLong()
            assertEquals(line, if (wide) id or (1L shl 40) else id, frame.key)
        }
        assertEquals(4, framed)
    }
}
