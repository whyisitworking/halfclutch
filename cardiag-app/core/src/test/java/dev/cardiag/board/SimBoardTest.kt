package dev.cardiag.board

import dev.cardiag.files.Canlog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimBoardTest {
    private val clock = FakeClock()
    private val capture = javaClass.getResourceAsStream("/engine-off.log")!!.use { Canlog.read(it) }

    private fun SimBoard.ask(command: String): String {
        write("$command\r".toByteArray())
        val buffer = ByteArray(64)
        val n = read(buffer, 10)
        return String(buffer, 0, maxOf(n, 0), Charsets.ISO_8859_1)
    }

    private fun framesIn(seconds: Int, speed: Float): Int {
        val board = SimBoard(capture, clock, speed, wait = { clock.ms += it })
        val session = BoardSession(board, clock)
        session.open()
        val end = clock.ms + seconds * 1000
        var frames = 0
        session.run(object : BoardListener by Deaf {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                if (clock.ms >= end) session.stop() else frames++
            }
        }, {})
        return frames
    }

    @Test fun readsTheLog() {
        assertEquals(16_091, capture.size)
        assertEquals(TimedLine(0, "t2C080100000000000000"), capture.first())
    }

    @Test fun simKeepsRealRate() {
        val one = framesIn(10, 1f)
        assertTrue("$one", one in 10_000..11_500)
        val two = framesIn(10, 2f)
        assertTrue("$two", two in 20_000..23_000)
    }

    @Test fun loopsPastTheEndOfTheCapture() {
        val n = framesIn(40, 1f)
        assertTrue("$n", n in 40_000..46_000)
    }

    @Test fun answersLikeTheFirmware() {
        val board = SimBoard(emptyList(), clock, wait = { clock.ms += it })
        assertEquals("NCDG1\r", board.ask("N"))
        assertEquals("V1013\r", board.ask("V")) // the board the car has now: it listens, it does not ask this app's questions
        assertEquals("F00\r", board.ask("F"))
        assertEquals("\u0007", board.ask("X"))
        assertEquals("\u0007", board.ask("t7E080221010000000000"))
    }

    @Test fun statusClearsOnceRead() {
        val board = SimBoard(emptyList(), clock, wait = { clock.ms += it }).apply { status = 0x01 }
        assertEquals("F01\r", board.ask("F"))
        assertEquals("F00\r", board.ask("F"))
    }

    @Test fun smallBufferLosesNothing() {
        val board = SimBoard(listOf(TimedLine(0, "t2C080100000000000000")), clock, loop = false, wait = { clock.ms += it })
        board.write("L\r".toByteArray())
        val text = StringBuilder()
        val buffer = ByteArray(5)
        repeat(20) { val n = board.read(buffer, 1); if (n > 0) text.append(String(buffer, 0, n)) }
        assertEquals("\rt2C080100000000000000\r", text.toString())
    }
}
