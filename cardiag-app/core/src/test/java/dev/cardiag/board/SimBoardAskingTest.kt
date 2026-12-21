package dev.cardiag.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimBoardAskingTest {
    private val clock = FakeClock()
    private val buffer = ByteArray(8192)

    private fun board(lines: List<TimedLine>, car: SimCar = SimCar()) =
        SimBoard(lines, clock, version = "V1014", wait = { clock.ms += it }, car = car.asBoardCar)

    private fun SimBoard.say(text: String): String {
        write((text + "\r").toByteArray())
        return hear()
    }

    private fun SimBoard.hear(forMs: Int = 400): String {
        val sb = StringBuilder()
        val end = clock.ms + forMs
        while (clock.ms < end) { val n = read(buffer, 10); if (n > 0) sb.append(String(buffer, 0, n, Charsets.ISO_8859_1)) }
        return sb.toString()
    }

    @Test fun anIdTheCarIsHeardUsingIsRefused() {
        val b = board(listOf(TimedLine(0, "t7E280000000000000000"), TimedLine(10, "t2C080100000000000000")))
        b.say("O")
        assertTrue(b.say("t7E280221010000000000").contains('\u0007'))
        assertTrue(b.say("t7E580221010000000000").contains("z\r"))
    }

    @Test fun aPendingReplyIdIsRefusedOnlyUntilTheReplyWindowIsOver() {
        val b = board(emptyList())
        b.say("O")
        assertTrue(b.say("t7E080221010000000000").contains("z\r"))
        // the module may be about to answer on 7E8
        assertTrue(b.say("t7E880221010000000000").contains('\u0007'))
        b.hear(1_200) // nothing came in the reply window
        assertTrue(b.say("t7E880221010000000000").contains("z\r"))
    }

    @Test fun theNextBlockOfTheSweepIsNotSkipped() {
        val b = board(emptyList())
        b.say("O")
        for (id in 0x700..0x717) assertTrue("%03X".format(id), b.say("t%03X80221010000000000".format(id)).contains("z\r"))
    }

    @Test fun anIdAnsweredOnStaysRefused() {
        val b = board(emptyList(), SimCar().apply { module(0x7E0).answer("2101", 0x61, 0x01, 5) })
        b.say("O")
        assertTrue(b.say("t7E080221010000000000").contains("z\r"))
        b.hear(6_000)
        assertTrue(b.say("t7E880221010000000000").contains('\u0007'))
    }

    @Test fun aLongReplyBringsTheEchoOfTheBoardsFlowControlAfterItsFirstFrame() {
        val b = board(emptyList(), SimCar().apply { module(0x7E0).answer("1A80", 0x5A, 0x80, *IntArray(20) { it }) })
        b.say("O")
        val lines = b.say("t7E08021A800000000000").split('\r')
        val first = lines.indexOfFirst { it.startsWith("t7E88") && it[5] == '1' }
        assertTrue(first >= 0)
        assertEquals("t7E083000000000000000", lines[first + 1])
        assertEquals(1, lines.count { it.startsWith("t7E0830") })
        assertTrue(lines[first + 2].startsWith("t7E8821"))
    }

    @Test fun noFlowControlForAShortReplyOrABroadcast() {
        val b = board(emptyList(), SimCar().apply { module(0x7E0).answer("0100", 0x41, 0x00, 1).answer("0902", 0x49, 0x02, *IntArray(17) { 0x41 }) })
        b.say("O")
        assertTrue(!b.say("t7E080201000000000000").contains("t7E0830"))
        assertTrue(!b.say("t7DF80209020000000000").contains("t7DF830"))
    }

    @Test fun broadcastIsAlwaysAllowed() {
        val b = board(listOf(TimedLine(0, "t7DF80000000000000000")))
        b.say("O")
        assertTrue(b.say("t7DF80201000000000000").contains("z\r"))
        assertTrue(b.say("t7DF80201000000000000").contains("z\r"))
    }
}

class SimCarTest {
    @Test fun consecutiveFramesWrapAtTwoF() {
        val car = SimCar().apply { module(0x7E0).answer("2101", *IntArray(130) { 0x61 }) }
        val lines = car.asBoardCar(dev.cardiag.asking.Request.of(0x7E0, 0x21, 0x01)!!)
        val pci = lines.map { it.text.substring(5, 7).toInt(16) }
        assertEquals(0x10, pci[0])
        assertEquals((1..pci.lastIndex).map { 0x20 or (it and 0x0F) }, pci.drop(1))
        assertTrue(pci.size > 17)
        assertEquals(0x20, pci[16])
    }

    @Test fun broadcastIsAnsweredByEveryModuleThatKnowsIt() {
        val car = SimCar().apply {
            module(0x7E0).answer("0100", 0x41, 0x00, 1)
            module(0x7A0).answer("0100", 0x41, 0x00, 2)
            module(0x7B0).silent("0100")
        }
        val ids = car.asBoardCar(dev.cardiag.asking.Request.of(0x7DF, 0x01, 0x00)!!).map { it.text.substring(1, 4) }
        assertEquals(setOf("7E8", "7A8"), ids.toSet())
    }
}
