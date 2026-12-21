package dev.cardiag.board

import dev.cardiag.asking.Request
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList

data class TimedLine(val tMs: Long, val text: String)

/** Reads a raw log written by this app or by tools/canlog.py. */
fun readCanlog(input: InputStream): List<TimedLine> = input.bufferedReader().lineSequence()
    .filter { it.isNotEmpty() && it[0] != '#' }
    .mapNotNull { row -> row.substringBefore(' ').toLongOrNull()?.let { TimedLine(it, row.substringAfter(' ')) } }
    .toList()

/**
 * A pretend board that answers as firmware/core/slcan.c does and replays recorded traffic,
 * [speed] times as fast as it was recorded. For tests, the demo and timing.
 */
class SimBoard(
    private val lines: List<TimedLine>,
    private val now: () -> Long,
    private val speed: Float = 1f,
    /** The answer to `V`: by default V1013, which listens but is too old to ask (D52). */
    private val version: String = "V1013",
    private val loop: Boolean = true,
    private val wait: (Long) -> Unit = { Thread.sleep(it) },
    /** What the car answers to a request, as lines offset from the moment it was sent. */
    private val car: ((Request) -> List<TimedLine>)? = null,
) : BoardPort {
    /** Every command received, in order, without its CR. */
    val written: MutableList<String> = CopyOnWriteArrayList()

    /** Flags the next "F" reports; reading clears them. */
    @Volatile var status = 0

    @Volatile private var gone = false
    @Volatile private var silent = false
    @Volatile private var hung = false
    private var streaming = false
    private var mayTransmit = false
    private class Due(val at: Long, val seq: Long, val text: String, val heard: Boolean)
    private var seq = 0L
    private val due = java.util.PriorityQueue<Due>(compareBy<Due>({ it.at }, { it.seq }))
    private val heard = java.util.BitSet(0x800)
    /** Like heard_t's pending reply id (Ruling Y): the reply id of the last request, refused until [pendingUntil]. */
    private var pendingId = -1
    private var pendingUntil = 0L

    private fun hear(line: String) {
        if (line.length >= 4 && line[0] == 't') line.substring(1, 4).toIntOrNull(16)?.let { heard.set(it) }
    }
    private var startedAt = 0L
    private var next = 0
    private var lap = 0L
    private val lapMs = if (lines.isEmpty()) 1L else lines.last().tMs + 1
    private var out = ByteArray(0)
    private var outAt = 0

    fun unplug() { gone = true; pulled = true }

    @Volatile private var pulled = false
    override val unplugged: Boolean get() = pulled

    /** Reads start failing, though nothing said the board was pulled out. */
    fun failReads() { gone = true }

    /** Writes start failing; reads go on. */
    fun failWrites() { writesFail = true }

    @Volatile private var writesFail = false

    /** The car goes quiet; the board still answers. */
    fun silence(on: Boolean) { silent = on }

    /** The board itself stops answering, though it is still plugged in. */
    fun hang() { hung = true }

    override fun write(bytes: ByteArray) {
        if (gone || writesFail) throw IOException("board unplugged")
        String(bytes, Charsets.US_ASCII).split('\r').dropLast(1).forEach { command ->
            written += command
            if (!hung) reply(answer(command))
        }
    }

    private fun answer(command: String): String = when (command) {
        "" -> "\r"
        "O" -> { start(); mayTransmit = true; "\r" }
        "L" -> { start(); mayTransmit = false; "\r" }
        "C" -> { streaming = false; mayTransmit = false; "\r" }
        "N" -> "NCDG1\r"
        "V" -> "$version\r"
        "F" -> "F%02X\r".format(status).also { status = 0 }
        else -> if (command.startsWith("t")) transmit(command) else "\u0007"
    }

    private fun start() {
        if (!streaming) { streaming = true; startedAt = now(); next = 0; lap = 0 }
    }

    /** Like the board: refused with BEL unless open to ask and a valid request line; else "z", the frame echoed, the car's answer to come. */
    private fun transmit(command: String): String {
        val id = command.drop(1).take(3).toIntOrNull(16)
        val hex = command.drop(5)
        val valid = mayTransmit && id != null && command.length == 21 && command[4] == '8' && hex.all { it in "0123456789ABCDEFabcdef" }
        if (!valid) return "\u0007"
        val bytes = hex.chunked(2).map { it.toInt(16) }
        val request = if (bytes[0] in 1..7) Request.of(id, *bytes.subList(1, 1 + bytes[0]).toIntArray()) else null
        if (request == null) return "\u0007"
        // like heard_t: a physical request to an id the car is heard using, or to the reply id of the last request
        // while that reply may still come, is refused; 0x7DF always passes
        val at = now()
        if (id != 0x7DF && (heard.get(id) || (id == pendingId && at <= pendingUntil))) return "\u0007"
        if (id != 0x7DF) {
            // the board holds it up to 5.5 s, but lets it go when its tester disarms: a reply's first frame, or no
            // reply in 1.5 s. A reply marks the id heard for good, so only the silent case is timed here.
            pendingId = id + 8
            pendingUntil = at + REPLY_WINDOW_MS
        }
        due += Due(at, seq++, command + "\r", false)
        var flowControl = id == 0x7DF // the board answers only a physical request's first frame, once
        car?.invoke(request)?.forEach {
            due += Due(at + it.tMs, seq++, it.text + "\r", true)
            if (!flowControl && isFirstFrame(it.text, id + 8)) {
                flowControl = true
                // the board's own flow control (firmware/core/isotp.c), echoed like every frame it sends
                due += Due(at + it.tMs, seq++, "t%03X83000000000000000\r".format(id), false)
            }
        }
        return "z\r"
    }

    private fun isFirstFrame(line: String, from: Int): Boolean =
        line.length == 21 && line[0] == 't' && line.substring(1, 4).toIntOrNull(16) == from && line[4] == '8' && line[5] == '1'

    private fun reply(text: String) {
        out = out.copyOfRange(outAt, out.size) + text.toByteArray(Charsets.ISO_8859_1)
        outAt = 0
    }

    override fun read(buffer: ByteArray, timeoutMs: Int): Int {
        val giveUp = now() + timeoutMs
        while (true) {
            if (gone) return -1
            if (outAt == out.size) collectDueFrames()
            val n = minOf(buffer.size, out.size - outAt)
            if (n > 0) {
                System.arraycopy(out, outAt, buffer, 0, n)
                outAt += n
                return n
            }
            if (now() >= giveUp) return 0
            wait(1)
        }
    }

    private fun collectDueFrames() {
        if (!streaming || hung) return
        val text = StringBuilder()
        while (due.isNotEmpty() && due.peek().at <= now()) {
            val d = due.poll()
            if (!silent) { text.append(d.text); if (d.heard) hear(d.text) }
        }
        if (lines.isEmpty()) { if (text.isNotEmpty()) reply(text.toString()); return }
        val dueTime = ((now() - startedAt) * speed.toDouble()).toLong()
        while (next < lines.size && lap * lapMs + lines[next].tMs <= dueTime) {
            if (!silent) { text.append(lines[next].text).append('\r'); hear(lines[next].text) }
            if (++next == lines.size && loop) { next = 0; lap++ }
        }
        if (text.isNotEmpty()) reply(text.toString())
    }

    override fun close() { gone = true }

    private companion object {
        /** firmware/core/tester.h TESTER_REPLY_WINDOW_MS */
        const val REPLY_WINDOW_MS = 1_500L
    }
}
