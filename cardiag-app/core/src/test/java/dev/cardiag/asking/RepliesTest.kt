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

    @Test fun pleaseWaitExtendsTheWaitTo5500FromIt() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(5, 0x7D9, "03 7F 21 78 00 00 00 00")
        assertNull(r.expire(5_504, 1_000))
        assertEquals(Outcome.NO_REPLY, r.expire(5_505, 1_000)!!.outcome)
    }

    /** Each "please wait" starts a new 5,500 ms window from its own frame (ISO 14229-2's P2* per 0x78). */
    @Test fun eachPleaseWaitRestartsTheWait() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(5, 0x7D9, "03 7F 21 78 00 00 00 00")
        r.send(4_005, 0x7D9, "03 7F 21 78 00 00 00 00")
        assertNull(r.expire(5_600, 1_000))
        assertNull(r.expire(9_504, 1_000))
        val a = r.send(9_000, 0x7D9, "02 61 01 00 00 00 00 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
    }

    @Test fun aSecondPleaseWaitRunsOutFromItself() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(5, 0x7D9, "03 7F 21 78 00 00 00 00")
        r.send(4_005, 0x7D9, "03 7F 21 78 00 00 00 00")
        assertNull(r.expire(9_504, 1_000))
        assertEquals(Outcome.NO_REPLY, r.expire(9_505, 1_000)!!.outcome)
    }

    /** A module that asks for patience for ever is given up 30 s after the request. */
    @Test fun pleaseWaitsStopAfterThirtySeconds() {
        val r = ask(0x7D1, 0x21, 0x01)
        var t = 5L
        while (t < 29_000) { assertNull(r.send(t, 0x7D9, "03 7F 21 78 00 00 00 00")); assertNull(r.expire(t + 1, 1_000)); t += 4_000 }
        assertNull(r.expire(29_999, 1_000))
        assertEquals(Outcome.NO_REPLY, r.expire(30_000, 1_000)!!.outcome)
    }

    @Test fun pleaseWaitNeverShortensTheWait() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(5, 0x7D9, "03 7F 21 78 00 00 00 00")
        assertNull(r.expire(5_600, 8_000))
        assertEquals(Outcome.NO_REPLY, r.expire(8_000, 8_000)!!.outcome)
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

    @Test fun aLongReplyStillArrivingIsNotCutShort() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(900, 0x7D9, "10 14 61 01 00 01 02 03")
        r.send(1_400, 0x7D9, "21 04 05 06 07 08 09 0A")
        // the wait has run out, but the last frame came 200 ms ago
        assertNull(r.expire(1_600, 1_500))
        assertNull(r.expire(1_699, 1_500))
        assertEquals(Outcome.ANSWERED, r.send(1_690, 0x7D9, "22 0B 0C 0D 0E 0F 10 11")!!.outcome)
    }

    @Test fun aLongReplyThatStoppedIsCutShortAfterItsLastFrame() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(1_400, 0x7D9, "10 14 61 01 00 01 02 03")
        assertNull(r.expire(1_500, 1_500))
        assertEquals(Outcome.CUT_SHORT, r.expire(1_700, 1_500)!!.outcome)
    }

    @Test fun anotherIdIsOtherId() {
        val r = ask(0x7D1, 0x21, 0x01)
        val a = r.send(5, 0x7DA, "03 61 01 05 00 00 00 00")!!
        assertEquals(Outcome.OTHER_ID, a.outcome)
        assertArrayEquals(hex("61 01 05"), a.bytes)
    }

    @Test fun aLateReplyToAnotherQuestionIsNotAnotherId() {
        val r = ask(0x7D2, 0x21, 0x01)
        assertNull(r.send(5, 0x7D9, "03 61 02 05 00 00 00 00"))  // answers 21 02, not 21 01
        assertNull(r.send(6, 0x7D9, "03 7F 22 12 00 00 00 00"))  // refusal of another service
        assertTrue(r.pending(7))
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

    @Test fun lateReplyToEarlierRequestIsIgnored() {
        val r = ask(0x7D1, 0x21, 0x02)
        assertNull(r.send(5, 0x7D9, "03 61 01 05 00 00 00 00"))
        assertTrue(r.pending(6))
        assertEquals(Outcome.ANSWERED, r.send(7, 0x7D9, "03 61 02 05 00 00 00 00")!!.outcome)
    }

    @Test fun wrongDidEchoIsIgnored() {
        val r = ask(0x7D1, 0x22, 0xF1, 0x90)
        assertNull(r.send(5, 0x7D9, "04 62 F1 91 41 00 00 00"))
        assertEquals(Outcome.ANSWERED, r.send(6, 0x7D9, "04 62 F1 90 41 00 00 00")!!.outcome)
    }

    @Test fun refusalOfAnotherServiceIsIgnored() {
        val r = ask(0x7D1, 0x21, 0x01)
        assertNull(r.send(5, 0x7D9, "03 7F 22 12 00 00 00 00"))
        assertTrue(r.pending(6))
    }

    @Test fun lateMultiFrameReplyToAnotherRequestIsIgnored() {
        val r = ask(0x7D1, 0x21, 0x02)
        assertNull(r.send(5, 0x7D9, "10 28 61 01 FF FF FF FF"))
        assertNull(r.send(6, 0x7D9, "21 00 22 00 00 0F 49 62"))
        assertTrue(r.pending(7))
    }

    @Test fun serviceWithoutParameterMatchesOnService() {
        val r = ask(0x7DF, 0x03)
        assertEquals(Outcome.ANSWERED, r.send(5, 0x7E8 + 0, "02 43 00 00 00 00 00 00")!!.outcome)
    }

    @Test fun sequenceWrapsPastF() {
        val r = ask(0x7D1, 0x21, 0x01)
        val total = 6 + 7 * 17 // 17 consecutive frames: numbers 1..F then 0, 1
        r.send(0, 0x7D9, "1%X %02X 61 01 FF FF FF FF".format(total shr 8, total and 0xFF))
        var last: Answer? = null
        for (i in 1..17) last = r.send(i.toLong(), 0x7D9, "2%X 00 00 00 00 00 00 00".format(i and 0x0F))
        assertEquals(Outcome.ANSWERED, last!!.outcome)
        assertEquals(total, last.declared)
    }

    @Test fun secondModulesFirstFrameIsIgnoredOnFunctionalRequest() {
        val r = ask(0x7DF, 0x09, 0x02)
        assertNull(r.send(5, 0x7E8, "10 14 49 02 01 31 32 33"))
        assertNull(r.send(6, 0x7E9, "10 14 49 02 01 41 42 43"))
        assertNull(r.send(7, 0x7E8, "21 34 35 36 37 38 39 30"))
        val a = r.send(8, 0x7E8, "22 31 32 33 34 35 36 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertEquals(0x33, a.bytes[5].toInt())
    }

    @Test fun multiFrameNegativeResponseIsRefused() {
        val r = ask(0x7D1, 0x21, 0x01)
        // a refusal sent as first frame + consecutive frame: 7F 21 12 plus padding to 8 bytes
        assertNull(r.send(5, 0x7D9, "10 08 7F 21 12 00 00 00"))
        val a = r.send(6, 0x7D9, "21 00 00 00 00 00 00 00")!!
        assertEquals(Outcome.REFUSED, a.outcome)
        assertEquals(0x12, a.code)
    }

    @Test fun firstFrameDeclaringLessThan8IsIgnored() {
        val r = ask(0x7D1, 0x21, 0x01)
        assertNull(r.send(5, 0x7D9, "10 05 61 01 FF FF FF FF"))
        assertNull(r.expire(1_000, 1_000)!!.let { if (it.outcome == Outcome.NO_REPLY) null else it })
    }

    @Test fun singleFrameLengthZeroOrOver7IsIgnored() {
        val r = ask(0x7D1, 0x21, 0x01)
        assertNull(r.send(5, 0x7D9, "00 61 01 05 00 00 00 00"))
        assertNull(r.send(6, 0x7D9, "08 61 01 05 00 00 00 00"))
        assertTrue(r.pending(7))
    }

    @Test fun ourOwnFlowControlIsIgnored() {
        val r = ask(0x7D1, 0x21, 0x01)
        r.send(5, 0x7D9, "10 28 61 01 FF FF FF FF")
        assertNull(r.send(6, 0x7D1, "30 00 00 00 00 00 00 00"))
        assertNull(r.send(7, 0x7D9, "21 00 22 00 00 0F 49 62"))
        assertTrue(r.pending(8))
    }

    // D52's services: what each positive reply echoes (ISO 15031-5 for 06/0A, ISO 14230-3 for 18, ISO 14229-1 for 19)

    @Test fun mode06EchoesTheMid() {
        val r = ask(0x7D1, 0x06, 0x01)
        assertNull("a reply about another MID is not this one's", r.send(5, 0x7D9, "07 46 02 0B 24 00 10 00"))
        val a = r.send(6, 0x7D9, "07 46 01 0B 24 00 10 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertArrayEquals(hex("46 01 0B 24 00 10 00"), a.bytes)
    }

    @Test fun mode0AEchoesNothing() {
        val a = ask(0x7D1, 0x0A).send(5, 0x7D9, "04 4A 01 01 23 00 00 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertArrayEquals(hex("4A 01 01 23"), a.bytes)
    }

    @Test fun kwp18EchoesNothingItStartsWithTheNumberOfCodes() {
        val a = ask(0x7D1, 0x18, 0x02, 0xFF, 0x00).send(5, 0x7D9, "05 58 01 12 34 E0 00 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertArrayEquals(hex("58 01 12 34 E0"), a.bytes)
        assertEquals(Outcome.REFUSED, ask(0x7D1, 0x18, 0x00, 0xFF, 0x00).send(5, 0x7D9, "03 7F 18 11 00 00 00 00")!!.outcome)
    }

    @Test fun uds19RecordsMatchTheirCode() {
        val b = ask(0x7D1, 0x19, 0x04, 0xAB, 0xCD, 0xEF, 0xFF)
        assertNull("a late 59 04 for another code", b.send(5, 0x7D9, "07 59 04 12 34 56 2F 00"))
        assertNull("a late 59 06 for another code", b.send(6, 0x7D9, "07 59 06 AB CD EF 2F 00"))
        assertEquals(Outcome.ANSWERED, b.send(7, 0x7D9, "07 59 04 AB CD EF 2F 00")!!.outcome)
        val c = ask(0x7D1, 0x19, 0x06, 0xAB, 0xCD, 0xEF, 0xFF)
        assertNull(c.send(5, 0x7D9, "10 0A 59 06 12 34 56 2F"))
        assertEquals(Outcome.ANSWERED, c.send(6, 0x7D9, "07 59 06 AB CD EF 2F 01")!!.outcome)
    }

    @Test fun uds19EchoesTheSubFunction() {
        val r = ask(0x7D1, 0x19, 0x02, 0xFF)
        assertNull("a late 19 01 reply", r.send(5, 0x7D9, "06 59 01 FF 01 00 02 00"))
        assertNull(r.send(6, 0x7D9, "10 0B 59 02 FF 12 34 56"))
        val a = r.send(7, 0x7D9, "21 2F AB CD EF 08 00 00")!!
        assertEquals(Outcome.ANSWERED, a.outcome)
        assertArrayEquals(hex("59 02 FF 12 34 56 2F AB CD EF 08"), a.bytes)
        val s = ask(0x7D1, 0x19, 0x04, 0x12, 0x34, 0x56, 0xFF)
        assertEquals(Outcome.ANSWERED, s.send(5, 0x7D9, "07 59 04 12 34 56 2F 00")!!.outcome)
        assertEquals(0x31, ask(0x7D1, 0x19, 0x06, 0x12, 0x34, 0x56, 0xFF).send(5, 0x7D9, "03 7F 19 31 00 00 00 00")!!.code)
    }
}
