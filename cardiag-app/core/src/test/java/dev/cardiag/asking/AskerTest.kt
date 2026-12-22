package dev.cardiag.asking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskerTest {
    private class Qs(var queue: MutableList<Request>, override var waitMs: Int = 1_500) : Questions {
        val answers = mutableListOf<Answer>()
        override fun next(): Request? = if (queue.isEmpty()) null else queue.removeAt(0)
        override fun answered(answer: Answer) { answers += answer }
    }

    private var t = 0L
    private val sent = mutableListOf<Request>()
    private val asker = Asker({ sent += it }, { t })
    private fun req(to: Int, vararg b: Int) = Request.of(to, *b)!!
    private fun frame(id: Int, vararg b: Int) = asker.onFrame(id, ByteArray(8) { b.getOrElse(it) { 0 }.toByte() }, 8)

    @Test fun oneAtATime() {
        asker.questions = Qs(mutableListOf(req(0x7D2, 0x21, 1), req(0x7D2, 0x21, 2)))
        asker.tick(); t = 10; asker.tick(); t = 100; asker.tick()
        assertEquals(1, sent.size)
        assertTrue(asker.busy)
    }

    @Test fun fiftyMsSpacing() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1), req(0x7D2, 0x21, 2)))
        asker.questions = q
        asker.tick()
        t = 20; frame(0x7DA, 3, 0x61, 1, 5)
        asker.tick()
        assertEquals(1, sent.size)
        t = 50; asker.tick()
        assertEquals(2, sent.size)
        assertEquals(Outcome.ANSWERED, q.answers[0].outcome)
    }

    @Test fun noReplyAfterWait() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1)))
        asker.questions = q
        asker.tick(); t = 1_499; asker.tick()
        assertTrue(q.answers.isEmpty())
        t = 1_500; asker.tick()
        assertEquals(Outcome.NO_REPLY, q.answers[0].outcome)
        assertTrue(!asker.busy)
    }

    @Test fun waitIsReadWhenSent() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1)), waitMs = 150)
        asker.questions = q
        asker.tick(); q.waitMs = 1_500; t = 200; asker.tick()
        assertEquals(Outcome.NO_REPLY, q.answers[0].outcome)
    }

    @Test fun heardIdIsNeverSent() {
        val q = Qs(mutableListOf(req(0x7E0, 0x21, 1), req(0x7DF, 0x01, 0)))
        asker.questions = q
        asker.heard(0x7E0); asker.heard(0x7DF)
        asker.tick()
        assertEquals(listOf(0x7DF), sent.map { it.to })
        assertEquals(Outcome.NOT_SENT, q.answers[0].outcome)
        assertNull(q.answers[0].code)
        assertEquals(0x7E0, q.answers[0].request.to)
    }

    @Test fun ourOwnEchoIsNotHeard() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1), req(0x7D2, 0x21, 2)))
        asker.questions = q
        asker.tick()
        asker.heard(0x7D2)      // the board echoes our request
        t = 100; frame(0x7DA, 3, 0x61, 1, 5)
        asker.tick()
        assertEquals(2, sent.size)
    }

    @Test fun pleaseWaitExtendsTo5500FromIt() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1)))
        asker.questions = q
        asker.tick()
        t = 10; frame(0x7DA, 3, 0x7F, 0x21, 0x78)
        t = 5_509; asker.tick()
        assertTrue(q.answers.isEmpty())
        t = 5_510; asker.tick()
        assertEquals(Outcome.NO_REPLY, q.answers[0].outcome)
    }

    @Test fun aLateReplyFromAnEarlierIdIsNotAPhantomModule() {
        val q = Qs(mutableListOf(req(0x7D1, 0x01, 0), req(0x7D2, 0x01, 0)), waitMs = 150)
        asker.questions = q
        asker.tick()                       // 0x7D1
        t = 150; asker.tick()              // times out, 0x7D2 sent
        assertEquals(Outcome.NO_REPLY, q.answers[0].outcome)
        assertEquals(2, sent.size)
        t = 160; frame(0x7D9, 6, 0x41, 0, 0xBE, 0x3F, 0xA8, 0x13)   // late reply to 0x7D1
        assertEquals(1, q.answers.size)
        assertTrue(asker.busy)
        t = 170; frame(0x7DA, 6, 0x41, 0, 0xBE, 0x3F, 0xA8, 0x13)
        assertEquals(Outcome.ANSWERED, q.answers[1].outcome)
        assertEquals(0x7D2, q.answers[1].request.to)
    }

    @Test fun afterTheEchoAFurtherFrameOnTheIdIsHeard() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1), req(0x7D2, 0x21, 2)))
        asker.questions = q
        asker.tick()
        asker.heard(0x7D2)                 // our echo
        t = 10; frame(0x7DA, 3, 0x61, 1, 5)
        asker.heard(0x7D2)                 // the car's own use of the id
        t = 100; asker.tick()
        assertEquals(1, sent.size)
        assertEquals(Outcome.NOT_SENT, q.answers[1].outcome)
    }

    @Test fun skipsAreBoundedPerTick() {
        val q = object : Questions {
            var n = 0
            override val waitMs = 150
            override fun next(): Request? = Request.of(0x7D2, 0x21, 1)
            override fun answered(answer: Answer) { n++ }
        }
        asker.heard(0x7D2)
        asker.questions = q
        asker.tick()
        assertTrue(q.n <= 16)
        assertTrue(sent.isEmpty())
    }

    @Test fun swappingQuestionsDropsTheRequestInFlight() {
        val a = Qs(mutableListOf(req(0x7D2, 0x21, 1)))
        val b = Qs(mutableListOf())
        asker.questions = a
        asker.tick()
        asker.questions = b
        assertTrue(!asker.busy)
        frame(0x7DA, 3, 0x61, 1, 5)
        t = 5_000; asker.tick()
        assertTrue(a.answers.isEmpty() && b.answers.isEmpty())
    }

    @Test fun clearingQuestionsDropsTheRequestInFlight() {
        val a = Qs(mutableListOf(req(0x7D2, 0x21, 1)))
        asker.questions = a
        asker.tick()
        asker.questions = null
        assertTrue(!asker.busy)
        asker.tick(); frame(0x7DA, 3, 0x61, 1, 5)
        assertTrue(a.answers.isEmpty())
    }

    @Test fun nothingHappensWithoutQuestionsOrWithNoMoreQuestions() {
        asker.tick(); frame(0x7DA, 3, 0x61, 1, 5)
        assertTrue(sent.isEmpty())
        asker.questions = Qs(mutableListOf())
        asker.tick()
        assertTrue(sent.isEmpty() && !asker.busy)
    }

    @Test fun aReplyIdHeardFromTheCarIsSkippedLater() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1), req(0x7DA, 0x21, 1)))
        asker.questions = q
        asker.tick()
        asker.heard(0x7D2)                 // our echo
        t = 10; asker.heard(0x7DA); frame(0x7DA, 3, 0x61, 1, 5)   // the module's reply is car traffic
        t = 100; asker.tick()
        assertEquals(1, sent.size)
        assertEquals(Outcome.NOT_SENT, q.answers[1].outcome)
        assertEquals(0x7DA, q.answers[1].request.to)
    }

    @Test fun aBroadcastReplyIsNotDroppedAfterAskingTheEcuDirectly() {
        val q = Qs(mutableListOf(req(0x7E0, 0x01, 0), req(0x7DF, 0x01, 0)))
        asker.questions = q
        asker.tick()
        t = 10; frame(0x7E8, 6, 0x41, 0, 0xBE, 0x3F, 0xA8, 0x13)
        t = 100; asker.tick()
        assertEquals(0x7DF, sent[1].to)
        t = 110; frame(0x7E8, 6, 0x41, 0, 0xBE, 0x3F, 0xA8, 0x13)
        assertEquals(Outcome.ANSWERED, q.answers[1].outcome)
        assertEquals(0x7DF, q.answers[1].request.to)
    }

    /** What the reader does with every frame: [Asker.heard], then [Asker.onFrame]. */
    private fun seen(id: Int, vararg b: Int) {
        val data = ByteArray(8) { b.getOrElse(it) { 0 }.toByte() }
        asker.heard(id, data, 8)
        asker.onFrame(id, data, 8)
    }

    @Test fun ourOwnFlowControlEchoIsNotHeard() {
        val q = Qs(mutableListOf(req(0x7E0, 0x21, 1), req(0x7E0, 0x21, 2)))
        asker.questions = q
        asker.tick()
        t = 5; seen(0x7E0, 2, 0x21, 1)                          // the board's echo of our request
        t = 10; seen(0x7E8, 0x10, 0x0A, 0x61, 1, 1, 2, 3, 4)   // first frame
        t = 11; seen(0x7E0, 0x30, 0, 0)                         // the board's own flow control, echoed
        t = 15; seen(0x7E8, 0x21, 5, 6, 7, 8, 9)               // consecutive frame
        t = 60; asker.tick()
        assertEquals(Outcome.ANSWERED, q.answers[0].outcome)
        assertEquals(2, sent.size)
    }

    @Test fun aRequestTheBoardRefusesIsSettledAtOnceAsNotSent() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1), req(0x7D3, 0x21, 1)))
        asker.questions = q
        asker.tick()
        t = 2; assertTrue(asker.refused())
        assertEquals(1, q.answers.size)
        assertEquals(Outcome.NOT_SENT, q.answers[0].outcome)
        assertEquals(Answer.REFUSED_BY_BOARD, q.answers[0].code)
        assertTrue(!asker.busy)
        // no echo comes for a refused request: the car's next frame on that id is the car's
        seen(0x7D2, 5, 1, 2, 3)
        t = 50; asker.tick()
        assertEquals(0x7D3, sent[1].to)
    }

    @Test fun aRefusalAfterTheBoardTookTheRequestIsNotOurs() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1)))
        asker.questions = q
        asker.tick()
        asker.accepted()
        assertTrue(!asker.refused())
        assertTrue(q.answers.isEmpty())
        assertTrue(asker.busy)
    }

    @Test fun aRefusalOfARequestAlreadyTimedOutIsOnlyCounted() {
        val q = Qs(mutableListOf(req(0x7D2, 0x21, 1), req(0x7D3, 0x21, 1)), waitMs = 150)
        asker.questions = q
        asker.tick()
        t = 150; asker.tick()                    // 7D2 timed out, 7D3 sent
        assertTrue(!asker.refused())             // the late BEL was 7D2's: already settled
        assertTrue(asker.busy)
        assertTrue(asker.refused())              // 7D3's own
        assertEquals(Answer.REFUSED_BY_BOARD, q.answers[1].code)
    }

    @Test fun duringABroadcastOnlyEngineReplyIdsSkipTheLateReplyDrop() {
        val q = Qs(mutableListOf(req(0x7D2, 0x01, 0), req(0x7DF, 0x01, 0)), waitMs = 150)
        asker.questions = q
        asker.tick()
        t = 150; asker.tick()                    // 7D2 timed out, 7DF sent
        assertEquals(0x7DF, sent[1].to)
        t = 160; frame(0x7DA, 6, 0x41, 0, 0xBE, 0x3F, 0xA8, 0x13)   // late reply to 7D2
        assertEquals(1, q.answers.size)
        t = 170; frame(0x7E8, 6, 0x41, 0, 0xBE, 0x3F, 0xA8, 0x13)
        assertEquals(Outcome.ANSWERED, q.answers[1].outcome)
        assertEquals(0x7E8, q.answers[1].from)
    }
}
