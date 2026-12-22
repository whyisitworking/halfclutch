package dev.cardiag.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.io.IOException
import java.nio.ByteBuffer

/**
 * The adapter's USB side as its firmware and library have it: messages come in bursts and each takes two packets; a
 * packet needs a slot the phone listens in; commands are read only between bursts, one is held at a time, and the next is
 * not taken before that one is read; a phone that does not listen for 500 ms loses messages.
 */
private class BusyAdapter(private val clock: FakeClock, override val slots: Int = 16) : Wire {
    private val listening = ArrayDeque<Int>()
    private val done = ArrayDeque<Wire.Finished>()
    private val out = ArrayDeque<String>()
    private var held: String? = null
    private var offered: String? = null
    private var stuckSince = -1L
    var takesCommands = true
    var takesAll = true
    var working = true
    var closed = false
    var lostPackets = 0
    var sentPackets = 0
    val commands = mutableListOf<String>()

    private fun pass() {
        clock.ms++
        if (clock.ms % 10 == 0L) repeat(9) { out += "t2C08"; out += "0100000000000000\r" }
        while (out.isNotEmpty() && listening.isNotEmpty()) {
            done += Wire.Arrived(listening.removeFirst(), ByteBuffer.wrap(out.removeFirst().toByteArray()))
            sentPackets++
            stuckSince = -1
        }
        if (out.isNotEmpty()) {
            if (stuckSince < 0) stuckSince = clock.ms
            if (clock.ms - stuckSince > 500) { lostPackets += out.size; out.clear(); stuckSince = -1 }
        } else held?.let {
            commands += it
            out += if (it == "F\r") "F00\r" else "z\r"
            held = null
        }
        if (takesCommands && held == null) offered?.let {
            held = it
            offered = null
            done += Wire.Sent(whole = takesAll)
        }
    }

    override fun listen(slot: Int) = working.also { listening += slot }
    override fun send(bytes: ByteArray): Boolean { check(offered == null) { "one at a time" }; offered = String(bytes); return working }
    override fun next(timeoutMs: Int): Wire.Finished? {
        val until = clock.ms + timeoutMs
        while (done.isEmpty() && clock.ms < until) pass()
        return done.removeFirstOrNull()
    }
    override fun close() { closed = true }

    /** The port as it was until 2026-12-23: a write waits until the board has taken it, and nothing is read meanwhile. */
    inner class WaitingPort : BoardPort {
        init { repeat(slots) { listen(it) } }
        override fun read(buffer: ByteArray, timeoutMs: Int): Int {
            val packet = next(timeoutMs) as Wire.Arrived? ?: return 0
            val n = packet.data.remaining()
            packet.data.get(buffer, 0, n)
            listen(packet.slot)
            return n
        }
        override fun write(bytes: ByteArray) {
            send(bytes)
            val until = clock.ms + 500
            while (done.none { it is Wire.Sent }) { if (clock.ms >= until) throw IOException("board gone"); pass() }
            done.removeAll { it is Wire.Sent }
        }
        override fun close() = Unit
    }
}

class QueuedPortTest {
    @get:Rule val noHanging: Timeout = Timeout.seconds(30)
    private val clock = FakeClock()
    private val adapter = BusyAdapter(clock)
    private val buffer = ByteArray(1024)

    /** A drive's traffic: a question every 50 ms, and the session's own `F` once a second right behind one. */
    private fun drive(port: BoardPort, forMs: Long): LinkEnd {
        val session = BoardSession(port, clock)
        var askAt = 0L
        return session.run(Deaf, {}) {
            if (clock.ms >= askAt) { askAt = clock.ms + 50; port.write("t7E0802010C0000000000\r".toByteArray()) }
            if (clock.ms >= forMs) session.stop()
        }
    }

    /** What broke the link 15 times on 2026-12-22 and 23. If this stops failing, the pretend adapter no longer shows it. */
    @Test fun aPortThatWaitsForItsWritesJams() {
        assertEquals(LinkEnd.SEND_FAILED, drive(adapter.WaitingPort(), 120_000))
    }

    @Test fun readingGoesOnWhileACommandWaits() {
        assertEquals(LinkEnd.STOPPED, drive(QueuedPort(adapter, clock), 120_000))
        assertEquals(0, adapter.lostPackets)
        assertTrue("${adapter.commands.size}", adapter.commands.count { it == "F\r" } >= 115 && adapter.commands.size > 2_000)
    }

    @Test fun commandsGoOutInOrder() {
        val port = QueuedPort(adapter, clock)
        val sent = List(20) { "t7E0802${"%02X".format(it)}\r" }
        sent.forEach { port.write(it.toByteArray()) }
        while (adapter.commands.size < sent.size) port.read(buffer, 10)
        assertEquals(sent, adapter.commands)
    }

    @Test fun aPacketLargerThanTheBufferIsReadInParts() {
        val port = QueuedPort(adapter, clock)
        val small = ByteArray(3)
        val text = StringBuilder()
        while (text.length < 22) { val n = port.read(small, 10); text.append(String(small, 0, n)) }
        assertTrue("$text", text.startsWith("t2C080100000000000000\r"))
    }

    @Test fun aCommandNeverTakenFailsButOnlyAfterAWhile() {
        adapter.takesCommands = false
        val port = QueuedPort(adapter, clock)
        port.write("F\r".toByteArray())
        while (clock.ms < 1_900) assertTrue(port.read(buffer, 10) >= 0)
        port.write("F\r".toByteArray())
        while (clock.ms < 2_100) assertTrue(port.read(buffer, 10) >= 0)
        assertThrows(IOException::class.java) { port.write("F\r".toByteArray()) }
        assertEquals(0, adapter.lostPackets)
    }

    @Test fun aCommandTakenInPartFailsTheNext() {
        adapter.takesAll = false
        val port = QueuedPort(adapter, clock)
        port.write("F\r".toByteArray())
        while (clock.ms < 50) port.read(buffer, 10)
        assertThrows(IOException::class.java) { port.write("F\r".toByteArray()) }
    }

    @Test fun pulledOutEndsTheReadAndSaysSo() {
        val port = QueuedPort(adapter, clock)
        assertFalse(port.unplugged)
        port.pulledOut()
        assertEquals(-1, port.read(buffer, 10))
        assertTrue(port.unplugged)
        assertThrows(IOException::class.java) { port.write("F\r".toByteArray()) }
    }

    @Test fun aBoardThatRefusesIsGone() {
        adapter.working = false
        val port = QueuedPort(adapter, clock)
        assertEquals(-1, port.read(buffer, 10))
        assertFalse(port.unplugged)
    }

    @Test fun closedOnce() {
        val port = QueuedPort(adapter, clock)
        port.close(); port.close()
        assertTrue(adapter.closed)
        assertThrows(IOException::class.java) { port.write("C\r".toByteArray()) }
    }

    /** Not "this isn't our board", which is never tried again. */
    @Test fun aBoardThatTakesNothingOnOpeningIsTriedAgain() {
        adapter.takesCommands = false
        assertEquals(OpenResult.Gone, BoardSession(QueuedPort(adapter, clock), clock).open())
    }
}
