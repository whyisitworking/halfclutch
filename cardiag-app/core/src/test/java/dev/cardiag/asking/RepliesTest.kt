package dev.cardiag.asking

import org.junit.Test
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class RepliesTest {
    private fun hex(s: String) = s.trim().split(" ").map { it.toInt(16).toByte() }.toByteArray()
    private fun Replies.send(at: Long, id: Int, s: String): Answer? = hex(s).let { feed(at, id, it, it.size) }
    private fun ask(to: Int, vararg b: Int) = Replies().also { it.expect(Request.of(to, *b)!!, 0) }

    private val scan = "61 01 FF FF FF FF 00 22 00 00 0F 49 62 8A 80 08 26 13 50 00 00 78 00 00 00 00 00 48 F1 6C FF 00 01 00"
    private val full = hex("$scan 00 00 00 00 00 00")

    @Test fun singleFrame() {
        val r = ask(0x7D1, 0x21, 0x01)
        val a = r.send(5, 0x7D9, "03 61 01 05 00 00 00 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertArrayEquals(hex("61 01 05"), a.bytes)
        assertEquals(3, a.declared)
        assertTrue(!r.pending(6))
    }

    @Test fun fortyBytesOverSixFrames() {
        val r = ask(0x7D1, 0x21, 0x01)
        assertNull(r.send(5, 0x7D9, "10 28 61 01 FF FF FF FF"))
        assertNull(r.send(6, 0x7D9, "21 00 22 00 00 0F 49 62"))
        assertNull(r.send(7, 0x7D9, "22 8A 80 08 26 13 50 00"))
        assertNull(r.send(8, 0x7D9, "23 00 78 00 00 00 00 00"))
        assertNull(r.send(9, 0x7D9, "24 48 F1 6C FF 00 01 00"))
        val a = r.send(10, 0x7D9, "25 00 00 00 00 00 00 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertEquals(40, a.declared)
        assertArrayEquals(full, a.bytes)
    }

    @Test fun refusal() {
        val r = ask(0x7D1, 0x21, 0x00)
        val a = r.send(5, 0x7D9, "03 7F 21 12 55 55 55 55")!!
        assertEquals(Outcome.REFUSED, a.outcome)
        assertEquals(0x12, a.code)
    }

    @Test fun pleaseWaitKeepsPending() {
        val r = ask(0x7D1, 0x21, 0x01)
        assertNull(r.send(5, 0x7D9, "03 7F 21 78 00 00 00 00"))
        assertTrue(r.pending(100))
        assertNull(r.expire(2_000, 1_000))
        val a = r.send(205, 0x7D9, "02 61 01 00 00 00 00 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
    }

    @Test fun pleaseWaitExtendsTheWaitTo5500() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(5, 0x7D9, "03 7F 21 78 00 00 00 00")
        assertNull(r.expire(5_499, 1_000))
        assertEquals(Outcome.NO_REPLY, r.expire(5_500, 1_000)!!.outcome)
    }

    @Test fun missingFrameIsAGap() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(5, 0x7D9, "10 28 61 01 FF FF FF FF")
        r.send(6, 0x7D9, "21 00 22 00 00 0F 49 62")
        val a = r.send(7, 0x7D9, "23 00 78 00 00 00 00 00")!!
        assertEquals(Outcome.GAP, a.outcome)
        assertEquals(40, a.declared)
    }

    @Test fun nothingBecomesNoReply() {
        val r = ask(0x7D1, 0x21, 0x01)
        assertNull(r.expire(999, 1_000))
        assertTrue(r.pending(999))
        val a = r.expire(1_000, 1_000)!!
        assertEquals(Outcome.NO_REPLY, a.outcome)
        assertTrue(!r.pending(1_001))
    }

    @Test fun firstFrameThenNothingIsCutShort() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(5, 0x7D9, "10 28 61 01 FF FF FF FF")
        val a = r.expire(1_000, 1_000)!!
        assertEquals(Outcome.CUT_SHORT, a.outcome)
        assertEquals(40, a.declared)
        assertArrayEquals(hex("61 01 FF FF FF FF"), a.bytes)
    }

    @Test fun anotherIdIsOtherId() {
        val r = ask(0x7D1, 0x21, 0x01)
        val a = r.send(5, 0x7DA, "03 61 01 05 00 00 00 00")!!
        assertEquals(Outcome.OTHER_ID, a.outcome)
        assertArrayEquals(hex("61 01 05"), a.bytes)
    }

    @Test fun broadcastsAndOurOwnEchoAreIgnored() {
        val r = ask(0x7D1, 0x21, 0x01)
        assertNull(r.send(1, 0x316, "00 00 00 00 00 00 00 00"))
        assertNull(r.send(2, 0x7D1, "02 21 01 00 00 00 00 00"))
        assertNull(r.send(3, 0x7D3, "02 21 01 00 00 00 00 00"))  // someone else's request
        assertTrue(r.pending(4))
        assertEquals(Outcome.ANSWERED, r.send(5, 0x7D9, "03 61 01 05 00 00 00 00")!!.outcome)
    }

    @Test fun functionalRequestTakesTheFirstReplyFromAnyEngineModule() {
        val r = ask(0x7DF, 0x01, 0x00)
        assertNull(r.send(1, 0x7DF, "02 01 00 00 00 00 00 00"))
        val a = r.send(5, 0x7DF + 13, "06 41 00 BE 3F A8 13 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertNotNull(a)
    }

    @Test fun nothingInFlightMeansNothingToSay() {
        val r = Replies()
        assertNull(r.send(1, 0x7D9, "03 61 01 05 00 00 00 00"))
        assertTrue(!r.pending(0))
    }
}
