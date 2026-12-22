package dev.cardiag.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimBoardAskingTest {
    private val clock = FakeClock()
    private val buffer = ByteArray(8192)

    /** A board that takes `O` at once ([openAfterMs] 0), unless a test is about when it does. */
    private fun board(lines: List<TimedLine>, car: SimCar = SimCar(), openAfterMs: Long = 0) =
        SimBoard(lines, clock, version = "V1015", wait = { clock.ms += it }, car = car.asBoardCar, openAfterMs = openAfterMs)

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

    /** Each request in flight has its own pending reply id and window (V1015): a later request never releases an earlier one. */
    @Test fun eachRequestHasItsOwnPendingReplyId() {
        val b = board(emptyList())
        b.say("O")                                                         // 0 to 400 ms
        assertTrue(b.say("t7E080221010000000000").contains("z\r"))        // 7E8 waited on until 1,900
        b.hear(600)
        assertTrue(b.say("t7E180221010000000000").contains("z\r"))        // at 1,400: 7E9 until 2,900
        assertTrue(b.say("t7E880221010000000000").contains('\u0007'))     // at 1,800
        assertTrue(b.say("t7E980221010000000000").contains('\u0007'))     // at 2,200, when 7E8's window is over
        assertTrue(b.say("t7E880221010000000000").contains("z\r"))        // at 2,600
    }

    /** A request to 0x7DF makes every engine reply id pending, 7E8 to 7EF. */
    @Test fun aBroadcastMakesEveryEngineReplyIdPending() {
        val b = board(emptyList())
        b.say("O")
        b.write(("t7DF80201000000000000\r" + (0x7E8..0x7EF).joinToString("") { "t%03X80221010000000000\r".format(it) }).toByteArray())
        val heard = b.hear(100)
        assertEquals(heard, 8, heard.count { it == '\u0007' })
        assertTrue(b.say("t7E080221010000000000").contains("z\r"))
    }

    /** "Please wait" holds its own request 5.5 s from the 0x78: a long reply that begins after the usual window still gets flow control. */
    @Test fun pleaseWaitHoldsOnlyItsOwnRequest() {
        val b = SimBoard(emptyList(), clock, version = "V1015", wait = { clock.ms += it }, openAfterMs = 0, car = { r ->
            if (r.to != 0x7E0) emptyList()
            else listOf(
                TimedLine(1_000, "t7E88037F217800000000"),
                TimedLine(6_000, "t7E881016610100010203"),
                TimedLine(6_010, "t7E882104050607080910"),
            )
        })
        b.say("O")
        b.write("t7E080221010000000000\rt7E180221010000000000\r".toByteArray())
        b.hear(2_000)
        assertTrue("7E9's window is over", b.say("t7E980221010000000000").contains("z\r"))
        val lines = b.hear(5_000).split('\r')
        assertEquals(1, lines.count { it == "t7E083000000000000000" })
    }

    /** Flow control goes to each request whose long reply begins, not only the last request's. */
    @Test fun flowControlForEachRequestInFlight() {
        val car = SimCar().apply {
            module(0x7E0).slow("2101", 300, 0x61, 0x01, *IntArray(20) { it })
            module(0x7E1).answer("2101", 0x61, 0x01, *IntArray(20) { it })
        }
        val b = board(emptyList(), car)
        b.say("O")
        b.write("t7E080221010000000000\rt7E180221010000000000\r".toByteArray())
        val lines = b.hear(1_000).split('\r')
        assertEquals(1, lines.count { it == "t7E083000000000000000" })
        assertEquals(1, lines.count { it == "t7E183000000000000000" })
    }

    /** A reply ends one wait on its id; the id waits, and a named request's long reply gets flow control, while any is left. */
    @Test fun eachReplyEndsOneWaitOnItsId() {
        var calls = 0
        val b = SimBoard(emptyList(), clock, version = "V1015", wait = { clock.ms += it }, openAfterMs = 0, car = { r ->
            if (r.to != 0x7E0) emptyList()
            else if (calls++ == 0) listOf(TimedLine(300, "t7E8803610100000000"))
            else listOf(TimedLine(600, "t7E881016610100010203"), TimedLine(610, "t7E882104050607080910"))
        })
        b.say("O")
        b.write("t7E080221010000000000\rt7E080221010000000000\r".toByteArray())
        val lines = b.hear(1_000).split('\r')
        // the first reply ended one wait; the second request's long reply still gets flow control
        assertEquals(1, lines.count { it == "t7E083000000000000000" })
    }

    /** A single frame ends a broadcast's wait before a named one: the named request's long reply still gets flow control. */
    @Test fun aSingleFrameEndsTheBroadcastsWaitFirst() {
        val b = SimBoard(emptyList(), clock, version = "V1015", wait = { clock.ms += it }, openAfterMs = 0, car = { r ->
            if (r.to == 0x7DF) listOf(TimedLine(5, "t7E8803410000000000"))
            else listOf(TimedLine(400, "t7E881016610100010203"), TimedLine(410, "t7E882104050607080910"))
        })
        b.say("O")
        b.write("t7E080221010000000000\rt7DF80201000000000000\r".toByteArray())
        val lines = b.hear(1_000).split('\r')
        assertEquals(1, lines.count { it == "t7E083000000000000000" })
    }

    /** `O` refused once the car has gone quiet leaves the board listening only, as `L` does: requests are refused. */
    @Test fun aRefusedOpenLeavesTheBoardListeningOnly() {
        val b = board(List(400) { TimedLine(it * 50L, "t2C080100000000000000") }, openAfterMs = 3_000)
        b.say("L")
        b.hear(3_500)
        assertTrue(!b.say("O").contains('\u0007'))
        assertTrue(b.say("t7E080221010000000000").contains("z\r"))
        b.silence(true)
        b.hear(1_500)
        assertTrue(b.say("O").contains('\u0007'))
        assertTrue(b.say("t7E180221010000000000").contains('\u0007'))
    }

    /** The bytes after a single frame's payload must be zero. */
    @Test fun paddingMustBeZero() {
        val b = board(emptyList())
        b.say("O")
        assertTrue(b.say("t7E0802210100000000AA").contains('\u0007'))
        assertTrue(b.say("t7E080221010000000000").contains("z\r"))
    }

    /** V1015 takes `O` only once it has heard the car for 3 s since it started. */
    @Test fun openIsRefusedUntilTheCarHasBeenHeardForThreeSeconds() {
        val car = List(200) { TimedLine(it * 50L, "t2C080100000000000000") }
        val b = board(car, openAfterMs = 3_000)
        b.say("L")
        b.hear(1_000)
        assertTrue(b.say("O").contains('\u0007'))
        assertTrue("not open: refused", b.say("t7E080221010000000000").contains('\u0007'))
        b.hear(2_100)
        assertTrue(!b.say("O").contains('\u0007'))
        assertTrue(b.say("t7E080221010000000000").contains("z\r"))
    }

    @Test fun openIsRefusedWhileTheCarIsSilent() {
        val b = board(emptyList(), openAfterMs = 3_000)
        b.say("L")
        b.hear(5_000)
        assertTrue(b.say("O").contains('\u0007'))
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
        val broadcast = b.say("t7DF80209020000000000")
        assertTrue(broadcast.contains("t7E88")) // the VIN came, in several frames
        assertTrue(!broadcast.contains("t7DF830") && !broadcast.contains("t7E0830"))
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
