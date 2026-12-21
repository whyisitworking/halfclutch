package dev.cardiag.board

import dev.cardiag.asking.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

/** Time that moves only when someone waits for it. */
class FakeClock(@Volatile var ms: Long = 0) : () -> Long {
    override fun invoke() = ms
}

object Deaf : BoardListener {
    override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) = Unit
    override fun onReply(text: String) = Unit
    override fun onRefused() = Unit
    override fun onDamaged() = Unit
}

class BoardSessionTest {
    @get:Rule val noHanging: Timeout = Timeout.seconds(30)
    private val clock = FakeClock()
    private val traffic = listOf(TimedLine(0, "t2C080100000000000000"), TimedLine(5, "t35080010637374000074"), TimedLine(10, "t2C080100000000000000"))
    private fun sim(version: String = "V1011") = SimBoard(traffic, clock, version = version, wait = { clock.ms += it })

    /** Runs the session until [untilMs], stopping it from inside the listener's thread. */
    private fun BoardSession.runUntil(untilMs: Long, statuses: MutableList<Int> = mutableListOf()) {
        run(object : BoardListener by Deaf {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                if (clock.ms >= untilMs) stop()
            }
        }, { statuses += it })
    }

    @Test fun opensListenOnly() {
        val board = sim()
        assertEquals(OpenResult.Ready(1011), BoardSession(board, clock).open())
        assertEquals(listOf("C", "N", "V", "L"), board.written)
    }

    @Test fun aV1013BoardListensButDoesNotAsk() {
        // V1013's guard refuses D52's services, so the app asks only of V1014 or newer
        val board = sim("V1013")
        val session = BoardSession(board, clock)
        assertEquals(OpenResult.Ready(1013), session.open())
        assertFalse(session.asks)
        assertEquals(1014, BoardSession.ASKING_VERSION)
    }

    @Test fun anOlderBoardListensButDoesNotAsk() {
        val board = sim("V1011")
        val session = BoardSession(board, clock)
        assertEquals(OpenResult.Ready(1011), session.open())
        assertFalse(session.asks)
        val request = Request.of(0x7E0, 0x21, 0x01)!!
        assertThrows(IllegalStateException::class.java) { session.send(request) }
        assertThrows(IllegalStateException::class.java) { session.startAsking() }
        assertTrue(board.written.none { it.startsWith("t") || it == "O" })
    }

    @Test fun aNewBoardIsOpenedToAskAndThenAsked() {
        val board = sim("V1014")
        val session = BoardSession(board, clock)
        assertEquals(OpenResult.Ready(1014), session.open())
        assertTrue(session.asks)
        session.startAsking()
        session.send(Request.of(0x7E0, 0x21, 0x01)!!)
        assertEquals(listOf("C", "N", "V", "L", "O", "t7E080221010000000000"), board.written)
        session.stopAsking()
        assertEquals("L", board.written.last())
    }

    @Test fun theBoardRefusesToTransmitUnlessOpenedToAsk() {
        val board = sim("V1014")
        board.write("L\r".toByteArray())
        board.write("t7E080221010000000000\r".toByteArray())
        val buffer = ByteArray(64)
        val n = board.read(buffer, 10)
        assertEquals("\r\u0007", String(buffer, 0, n, Charsets.ISO_8859_1))
    }

    @Test fun anAskedRequestIsEchoedAndAnswered() {
        val car = SimCar().apply { module(0x7E0).answer("2101", 0x61, 0x01, 0x02) }
        val board = SimBoard(traffic, clock, version = "V1014", wait = { clock.ms += it }, car = car.asBoardCar)
        val session = BoardSession(board, clock)
        session.open()
        session.startAsking()
        val seen = mutableListOf<String>()
        val replies = mutableListOf<String>()
        var sent = false
        val end = clock.ms + 300
        session.run(object : BoardListener by Deaf {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                seen += String(line, 0, lineLength, Charsets.US_ASCII)
                if (clock.ms >= end) session.stop()
            }
            override fun onReply(text: String) { replies += text }
        }, {}, { if (!sent) { sent = true; session.send(Request.of(0x7E0, 0x21, 0x01)!!) } })
        assertTrue("$replies", "z" in replies)
        assertTrue("$seen", "t7E080221010000000000" in seen)
        assertTrue("$seen", "t7E880361010200000000" in seen)
    }

    @Test fun onlyTheReaderThreadMaySend() {
        val board = sim("V1014")
        val session = BoardSession(board, clock)
        session.open()
        val request = Request.of(0x7E0, 0x21, 0x01)!!
        var inside: Throwable? = null
        var outside: Throwable? = null
        val end = clock.ms + 100
        session.run(object : BoardListener by Deaf {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                if (clock.ms >= end) session.stop()
            }
        }, {}, {
            if (inside == null && outside == null) {
                inside = runCatching { session.send(request) }.exceptionOrNull()
                val other = Thread { outside = runCatching { session.send(request) }.exceptionOrNull() }
                other.start(); other.join()
                runCatching { session.startAsking() }.exceptionOrNull().let { assertTrue("$it", it is IllegalStateException || it == null) }
            }
        })
        assertEquals(null, inside)
        assertTrue("$outside", outside is IllegalStateException)
        val other = Thread { outside = runCatching { session.stopAsking() }.exceptionOrNull() }
        other.start(); other.join()
        assertEquals(null, outside)  // not running: any thread may use it again
    }

    @Test fun opensWhileTrafficIsFlowing() {
        val board = sim()
        board.write("L\r".toByteArray())
        val buffer = ByteArray(256)
        repeat(20) { board.read(buffer, 10) }
        assertEquals(OpenResult.Ready(1011), BoardSession(board, clock).open())
    }

    @Test fun otherSerialDevice() {
        val written = mutableListOf<String>()
        val mute = object : BoardPort {
            override fun read(buffer: ByteArray, timeoutMs: Int): Int { clock.ms += timeoutMs; return 0 }
            override fun write(bytes: ByteArray) { written += String(bytes).trim() }
            override fun close() = Unit
        }
        assertEquals(OpenResult.NotOurBoard, BoardSession(mute, clock).open())
        assertTrue("${clock.ms}", clock.ms <= 2_000)
        assertEquals(listOf("C", "N"), written)
    }

    @Test fun oldFirmware() {
        val board = sim("V1010")
        assertEquals(OpenResult.TooOld(1010), BoardSession(board, clock).open())
        assertTrue("L" !in board.written)
    }

    @Test fun unpluggedWhileOpening() {
        val board = sim().apply { unplug() }
        assertEquals(OpenResult.Gone, BoardSession(board, clock).open())
    }

    @Test fun neverTransmits() {
        val board = sim()
        val session = BoardSession(board, clock)
        session.open()
        session.runUntil(clock.ms + 10_000)
        assertTrue(board.written.toString(), board.written.all { it in listOf("C", "N", "V", "L", "F") })
    }

    @Test fun pollsStatus() {
        val board = sim()
        val session = BoardSession(board, clock)
        session.open()
        val statuses = mutableListOf<Int>()
        session.runUntil(clock.ms + 10_000, statuses)
        assertTrue("${board.written.count { it == "F" }}", board.written.count { it == "F" } in 9..11)
        assertTrue("$statuses", statuses.size in 9..11 && statuses.all { it == 0 })
    }

    @Test fun reportsDroppedFrames() {
        val board = sim().apply { status = 0x01 }
        val session = BoardSession(board, clock)
        session.open()
        val statuses = mutableListOf<Int>()
        session.runUntil(clock.ms + 2_500, statuses)
        assertEquals(1, statuses.first())
    }

    @Test fun unplugEndsRun() {
        val board = sim()
        val session = BoardSession(board, clock)
        session.open()
        val end = clock.ms + 500
        session.run(object : BoardListener by Deaf {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                if (clock.ms >= end) board.unplug()
            }
        }, {})
        // returning at all is the point
        assertTrue(clock.ms < end + 1_000)
    }

    /** A hung adapter must not pass for a quiet car: run ends, and the keeper opens it again. */
    @Test fun anAdapterThatStopsAnsweringEndsRun() {
        val board = sim().apply { silence(true) }
        val session = BoardSession(board, clock)
        session.open()
        board.hang()
        val from = clock.ms
        session.run(Deaf, {})
        assertTrue("${clock.ms - from}", clock.ms - from in 3_000..5_000)
    }

    @Test fun stopWorksOnASilentBus() {
        val board = sim().apply { silence(true) }
        val session = BoardSession(board, clock)
        session.open()
        session.run(Deaf, { session.stop() })
    }
}

class BoardSessionStopTest {
    @Test fun stopEndsOpeningToo() {
        val clock = FakeClock()
        lateinit var session: BoardSession
        val mute = object : BoardPort {
            override fun read(buffer: ByteArray, timeoutMs: Int): Int { clock.ms += timeoutMs; session.stop(); return 0 }
            override fun write(bytes: ByteArray) = Unit
            override fun close() = Unit
        }
        session = BoardSession(mute, clock)
        assertEquals(OpenResult.Gone, session.open())
        assertTrue(clock.ms <= 100)
    }

    /** Stopped from another thread while a read was under way: nothing more may go out, not even from the tick after it. */
    @Test fun nothingIsSentOnceStopped() {
        val clock = FakeClock()
        val board = SimBoard(listOf(TimedLine(0, "t2C080100000000000000")), clock, version = "V1014", wait = { clock.ms += it })
        lateinit var session: BoardSession
        val port = object : BoardPort by board {
            @Volatile var armed = false
            override fun read(buffer: ByteArray, timeoutMs: Int): Int {
                val n = board.read(buffer, timeoutMs)
                if (armed) session.stop()
                return n
            }
        }
        session = BoardSession(port, clock)
        assertEquals(OpenResult.Ready(1014), session.open())
        session.startAsking()
        port.armed = true
        session.run(Deaf, {}) { session.send(Request.of(0x7E0, 0x21, 0x01)!!) }
        assertTrue(board.written.toString(), board.written.none { line -> line.startsWith("t") })
    }
}
