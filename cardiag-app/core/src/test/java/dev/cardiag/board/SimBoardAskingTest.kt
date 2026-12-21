package dev.cardiag.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimBoardAskingTest {
    private val clock = FakeClock()
    private val buffer = ByteArray(8192)

    private fun board(lines: List<TimedLine>, car: SimCar = SimCar()) =
        SimBoard(lines, clock, version = "V1012", wait = { clock.ms += it }, car = car.asBoardCar)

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

    @Test fun anIdAnsweredOnIsRefusedAfterwards() {
        val b = board(emptyList())
        b.say("O")
        assertTrue(b.say("t7E080221010000000000").contains("z\r"))
        assertTrue(b.say("t7E880221010000000000").contains('\u0007'))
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
