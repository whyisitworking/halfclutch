package dev.cardiag.board

import org.junit.Assert.assertEquals
import org.junit.Test

class SlcanParserTest {
    private class Heard : BoardListener {
        val events = mutableListOf<String>()
        val ids = mutableSetOf<Int>()
        var frames = 0
        var damaged = 0
        override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
            frames++
            ids += id
            if (events.size < 50) {
                val bytes = (0 until length).joinToString(" ") { "%02X".format(data[it]) }
                events += "%X [%s] %s".format(id, bytes, String(line, 0, lineLength, Charsets.US_ASCII))
            }
        }
        override fun onReply(text: String) { events += "reply:$text" }
        override fun onRefused() { events += "refused" }
        override fun onDamaged() { damaged++ }
    }

    private fun hear(text: String, chunk: Int = Int.MAX_VALUE): Heard {
        val heard = Heard()
        val parser = SlcanParser(heard)
        text.chunked(minOf(chunk, maxOf(1, text.length))).forEach { val b = it.toByteArray(Charsets.ISO_8859_1); parser.feed(b, b.size) }
        return heard
    }

    private val a = "t2C080100000000000000"
    private val b = "t35080010637374000074"
    private val aHeard = "2C0 [01 00 00 00 00 00 00 00] $a"
    private val bHeard = "350 [00 10 63 73 74 00 00 74] $b"

    @Test fun oneFrame() = assertEquals(listOf(aHeard), hear("$a\r").events)

    @Test fun shortFrame() = assertEquals(listOf("123 [AB] t1231AB"), hear("t1231AB\r").events)

    @Test fun extendedFrame() = assertEquals(listOf("18DAF110 [01 FF] T18DAF110201FF"), hear("T18DAF110201FF\r").events)

    @Test fun splitAnywhere() = assertEquals(hear("$a\r$b\r").events, hear("$a\r$b\r", chunk = 1).events)

    @Test fun replyBetweenFrames() = assertEquals(listOf(aHeard, "reply:V1011", bHeard), hear("$a\rV1011\r$b\r").events)

    @Test fun bareReturnIsAnEmptyReply() = assertEquals(listOf("reply:"), hear("\r").events)

    @Test fun bellHasNoCarriageReturn() = assertEquals(listOf("refused", aHeard), hear("\u0007$a\r").events)

    @Test fun damagedLinesAreDropped() {
        val endless = "t".repeat(100)
        val heard = hear("t2C0801\rtXYZ80100000000000000\rt2C090100000000000000\r$endless\r$a\r")
        assertEquals(listOf(aHeard), heard.events)
        assertEquals("and every one is counted", 4, heard.damaged)
    }

    @Test fun onlyTheGivenCountIsRead() {
        val heard = Heard()
        val bytes = "$a\r$b\r".toByteArray()
        SlcanParser(heard).feed(bytes, a.length + 1)
        assertEquals(listOf(aHeard), heard.events)
    }

    @Test fun wholeCapture() {
        val text = javaClass.getResource("/engine-off.log")!!.readText().lines()
            .filter { it.isNotEmpty() && it[0] != '#' }.joinToString("") { it.substringAfter(' ') + "\r" }
        val heard = hear(text, chunk = 512)
        assertEquals(16_091, heard.frames)
        assertEquals(17, heard.ids.size)
    }
}
