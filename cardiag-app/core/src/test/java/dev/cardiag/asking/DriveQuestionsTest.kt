package dev.cardiag.asking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveQuestionsTest {
    private fun req(to: Int, vararg b: Int) = Request.of(to, *b)!!
    private fun answered(r: Request, vararg reply: Int) =
        Answer(r, Outcome.ANSWERED, null, reply.size, ByteArray(reply.size) { reply[it].toByte() }, 0, r.to + 8)
    private fun refused(r: Request) = Answer(r, Outcome.REFUSED, 0x12, 3, byteArrayOf(0x7F, r.service.toByte(), 0x12), 0, r.to + 8)
    private fun noReply(r: Request) = Answer(r, Outcome.NO_REPLY, null, 0, ByteArray(0), 0)
    private fun text(r: Request) = r.payload.joinToString("") { "%02X".format(it) }

    private val vin = "KMHCT41DAEU123456".map { it.code }.toIntArray()

    /** Everything asked in [n] calls, as "to:payload". */
    private fun DriveQuestions.ask(n: Int) = List(n) { next()!!.let { "%03X:%s".format(it.to, text(it)) } }

    /** A request never sent (the car uses its id, or the board refused it) is dropped at once: it would never be sent. */
    @Test fun aRequestNeverSentIsDropped() {
        val q = DriveQuestions(listOf(listOf(answered(req(0x7E0, 0x21, 0x01), 0x61, 0x01), answered(req(0x7D0, 0x21, 0x01), 0x61, 0x01))))
        val first = q.next()!!
        q.answered(Answer(first, Outcome.NOT_SENT, null, 0, ByteArray(0), 0))
        assertEquals(List(3) { "7D0:2101" }, q.ask(3))
    }

    /** A module that always cuts its reply short still answers: its request is never dropped. */
    @Test fun aModuleThatAlwaysCutsShortIsKept() {
        val r = req(0x7E0, 0x21, 0x01)
        val q = DriveQuestions(listOf(listOf(answered(r, 0x61, 0x01))))
        repeat(10) { q.answered(Answer(q.next()!!, Outcome.CUT_SHORT, null, 40, byteArrayOf(0x61, 0x01), 0, 0x7E8)) }
        assertEquals(List(2) { "7E0:2101" }, q.ask(2))
    }

    @Test fun onlyWhatMayBeAskedWhileDriving() {
        val scan = listOf(
            answered(req(0x7E0, 0x01, 0x00), 0x41, 0x00, 0x80, 0, 0, 1),
            answered(req(0x7E0, 0x01, 0x20), 0x41, 0x20, 0, 0, 0, 0),
            answered(req(0x7E0, 0x01, 0x05), 0x41, 0x05, 0x7B),
            answered(req(0x7E0, 0x02, 0x02, 0x00), 0x42, 0x02, 0x00, 0, 0),
            answered(req(0x7E0, 0x03), 0x43, 0x00),
            answered(req(0x7E0, 0x07), 0x47, 0x00),
            answered(req(0x7E0, 0x09, 0x02), 0x49, 0x02, 0x01, *vin),
            answered(req(0x7E0, 0x1A, 0x90), 0x5A, 0x90, *vin),
            answered(req(0x7E0, 0x1A, 0x80), 0x5A, 0x80, 1, 2, 3),
            answered(req(0x7E0, 0x21, 0x01), 0x61, 0x01, 1, 2, 3, 4),
            // a block that holds the VIN, and one that holds six of its characters
            answered(req(0x7E0, 0x21, 0x02), 0x61, 0x02, 9, *vin, 9),
            answered(req(0x7E0, 0x21, 0x03), 0x61, 0x03, 9, *vin.copyOfRange(4, 10), 9),
            // five characters are not the VIN
            answered(req(0x7E0, 0x21, 0x04), 0x61, 0x04, 9, *vin.copyOfRange(4, 9), 9),
            refused(req(0x7E0, 0x21, 0x05)),
            noReply(req(0x7E0, 0x21, 0x06)),
            answered(req(0x7E2, 0x22, 0xF1, 0x90), 0x62, 0xF1, 0x90, *vin),
            answered(req(0x7E2, 0x22, 0xF1, 0x87), 0x62, 0xF1, 0x87, 0x41, 0x42),
            answered(req(0x7E2, 0x22, 0xF1, 0xA0), 0x62, 0xF1, 0xA0, 0x01),
            answered(req(0x7E2, 0x22, 0x01, 0x00), 0x62, 0x01, 0x00, 0x01),
        )
        val q = DriveQuestions(listOf(scan))
        val asked = q.ask(20).toSet()
        assertEquals(setOf("7E0:0105", "7E0:2101", "7E0:2104", "7E2:22F1A0", "7E2:220100"), asked)
    }

    @Test fun drivesNeverAskTheD52Services() {
        val scan = listOf(
            answered(req(0x7E0, 0x06, 0x00), 0x46, 0x00, 0xC0, 0, 0, 0),
            answered(req(0x7E0, 0x06, 0x01), 0x46, 0x01, 0x0B, 0x24, 0x00, 0x10),
            answered(req(0x7E0, 0x0A), 0x4A, 0x00),
            answered(req(0x7E0, 0x18, 0x00, 0xFF, 0x00), 0x58, 0x00),
            answered(req(0x7E0, 0x18, 0x02, 0xFF, 0x00), 0x58, 0x01, 0x12, 0x34, 0xE0),
            answered(req(0x7E0, 0x19, 0x01, 0xFF), 0x59, 0x01, 0xFF, 0x01, 0x00, 0x01),
            answered(req(0x7E0, 0x19, 0x02, 0xFF), 0x59, 0x02, 0xFF, 0x12, 0x34, 0x56, 0x2F),
            answered(req(0x7E0, 0x19, 0x0A), 0x59, 0x0A, 0xFF),
            answered(req(0x7E0, 0x19, 0x03), 0x59, 0x03),
            answered(req(0x7E0, 0x19, 0x04, 0x12, 0x34, 0x56, 0xFF), 0x59, 0x04, 0x12, 0x34, 0x56, 0x2F, 0x01, 0x02),
            answered(req(0x7E0, 0x19, 0x06, 0x12, 0x34, 0x56, 0xFF), 0x59, 0x06, 0x12, 0x34, 0x56, 0x2F, 0x01, 0x02),
            answered(req(0x7E0, 0x21, 0x01), 0x61, 0x01, 1, 2, 3, 4),
        )
        for (a in scan.dropLast(1)) {
            assertTrue(text(a.request), !DriveQuestions.mayAsk(a.request))
            assertTrue(text(a.request), !DriveQuestions.keep(a))
        }
        assertEquals(setOf("7E0:2101"), DriveQuestions(listOf(scan, scan)).ask(30).toSet())
    }

    @Test fun blocksThatNeverChangedAreAskedOneRoundInTen() {
        val same = req(0x7E0, 0x21, 0x01)
        val live = req(0x7E0, 0x21, 0x02)
        val pid = req(0x7E0, 0x01, 0x05)
        val off = listOf(answered(same, 0x61, 1, 5, 5), answered(live, 0x61, 2, 0), answered(pid, 0x41, 5, 40))
        val idle = listOf(answered(same, 0x61, 1, 5, 5), answered(live, 0x61, 2, 9), answered(pid, 0x41, 5, 40))
        val q = DriveQuestions(listOf(off, idle))
        // rounds 0 and 10 ask all three, the other eighteen two each
        val asked = q.ask(3 + 9 * 2 + 3 + 9 * 2)
        assertEquals(2, asked.count { it == "7E0:2101" })
        assertEquals(20, asked.count { it == "7E0:2102" })
        assertEquals("01 PIDs every round, even unchanged", 20, asked.count { it == "7E0:0105" })
        assertEquals("7E0:2101", q.ask(3)[0])
    }

    @Test fun aBlockOnlyOneScanHadIsAskedEveryRound() {
        val one = req(0x7E0, 0x21, 0x01)
        val q = DriveQuestions(listOf(listOf(answered(one, 0x61, 1, 5)), emptyList()))
        assertEquals(List(12) { "7E0:2101" }, q.ask(12))
    }

    @Test fun aRequestThatNeverAnswersIsDropped() {
        val a = req(0x7E0, 0x21, 0x01)
        val b = req(0x7E0, 0x21, 0x02)
        val q = DriveQuestions(listOf(listOf(answered(a, 0x61, 1, 5), answered(b, 0x61, 2, 5))))
        repeat(3) {
            assertEquals(a, q.next()); q.answered(answered(a, 0x61, 1, 6))
            assertEquals(b, q.next()); q.answered(noReply(b))
        }
        assertEquals(listOf("7E0:2101", "7E0:2101"), q.ask(2))
        // one that answered once is kept through a miss
        q.answered(noReply(a)); q.answered(noReply(a)); q.answered(noReply(a))
        assertEquals("7E0:2101", q.ask(1).single())
        q.drop(a)
        assertNull(q.next())
    }

    @Test fun aReplyCutShortIsNotNeverAnswering() {
        val a = req(0x7E0, 0x21, 0x01)
        val q = DriveQuestions(listOf(listOf(answered(a, 0x61, 1, 5))))
        repeat(5) { assertEquals(a, q.next()); q.answered(Answer(a, Outcome.CUT_SHORT, null, 40, byteArrayOf(0x61, 1), 0, 0x7E8)) }
        assertEquals(a, q.next())
    }

    @Test fun nothingToAsk() {
        assertNull(DriveQuestions(emptyList()).next())
        assertTrue(DriveQuestions(listOf(listOf(noReply(req(0x7E0, 0x21, 1))))).isEmpty)
    }
}
