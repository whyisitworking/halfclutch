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
 *
 * Asking, it keeps firmware V1015's rules (core/tester.c, heard.c, bus_stats.c): `O` is refused (BEL) until the car's
 * messages have kept coming, with no gap over 1 s, for [openAfterMs], and a refused `O` leaves the board listening only,
 * as `L` does. A request is a single frame whose bytes after the payload are zero, to 0x7DF or to an id in 0x700..0x7F7
 * that is neither heard from the car (refused for good) nor pending. Each physical request to X adds a wait on X+8 that
 * asked the module by name, and one to 0x7DF a wait on each of its eight OBD reply ids. A wait lasts until a reply ends
 * it (a single frame ends a broadcast's wait first; a long reply's first frame a named one first), or 1.5 s pass with
 * none, or 5.5 s after the latest "please wait" from that id. An id is pending while any wait on it lasts. A first frame
 * gets the board's flow control to the id 8 below while a named wait lasts on its id; a broadcast's alone gets none.
 */
class SimBoard(
    private val lines: List<TimedLine>,
    private val now: () -> Long,
    private val speed: Float = 1f,
    /** The answer to `V`: by default V1013, which listens but is too old to ask (D52). The rules above are V1015's. */
    private val version: String = "V1013",
    private val loop: Boolean = true,
    private val wait: (Long) -> Unit = { Thread.sleep(it) },
    /** What the car answers to a request, as lines offset from the moment it was sent. */
    private val car: ((Request) -> List<TimedLine>)? = null,
    /** How long the car must have been heard before `O` is taken; 0 takes it at once, as a board on a bench test would. */
    private val openAfterMs: Long = OPEN_AFTER_MS,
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
    /** The first car message of the latest run with no gap over [STEADY_GAP_MS], and the latest, or -1. */
    private var runStartAt = -1L
    private var lastCarAt = -1L

    /** A request of ours waiting on a reply id until [until]; [named]: it asked the module by name. */
    private class Wait(var until: Long, val named: Boolean)
    /** The waits on each reply id. */
    private val pending = HashMap<Int, MutableList<Wait>>()

    private fun hear(line: String, at: Long) {
        if (line.length >= 4 && line[0] == 't') line.substring(1, 4).toIntOrNull(16)?.let { heard.set(it) }
        if (lastCarAt < 0 || at - lastCarAt > STEADY_GAP_MS) runStartAt = at
        lastCarAt = at
    }

    /** The waits on [id] still lasting at [at]; the ended ones are let go. */
    private fun waits(id: Int, at: Long): MutableList<Wait>? {
        val w = pending[id] ?: return null
        w.removeAll { at > it.until }
        if (w.isEmpty()) { pending.remove(id); return null }
        return w
    }

    private fun isPending(id: Int, at: Long) = waits(id, at) != null

    /** A reply ends one wait on its id: [named] first if one is, else the other kind. */
    private fun endOne(w: MutableList<Wait>, id: Int, named: Boolean) {
        val i = w.indexOfFirst { it.named == named }.takeIf { it >= 0 } ?: 0
        w.removeAt(i)
        if (w.isEmpty()) pending.remove(id)
    }

    /**
     * A frame from the car on [id], heard at [at], for a request waiting on it: a "please wait" holds it 5.5 s more; any
     * other single frame, or a long reply's first frame, starts the reply and ends the wait. That first frame gets flow
     * control if the request named the module; it is returned, to be sent after it.
     */
    private fun replyFrame(id: Int, line: String, at: Long): String? {
        val w = waits(id, at) ?: return null
        if (line.length < 7) return null
        return when (line.substring(5, 7).toInt(16) shr 4) {
            0 -> {
                val pleaseWait = line.length >= 13 && line.substring(7, 9) == "7F" && line.substring(11, 13) == "78"
                if (pleaseWait) w.forEach { it.until = maxOf(it.until, at + PLEASE_WAIT_MS) } else endOne(w, id, named = false)
                null
            }
            1 -> {
                val named = w.any { it.named }
                endOne(w, id, named = true)
                // the board's own flow control (firmware/core/isotp.c), echoed like every frame it sends
                if (named) "t%03X83000000000000000\r".format(id - 8) else null
            }
            else -> null
        }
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
        // refused, it listens only, as after L
        "O" -> if (carHeardFor(openAfterMs)) { start(); mayTransmit = true; "\r" } else { mayTransmit = false; "\u0007" }
        "L" -> { start(); mayTransmit = false; "\r" }
        "C" -> { streaming = false; mayTransmit = false; "\r" }
        "N" -> "NCDG1\r"
        "V" -> "$version\r"
        "F" -> "F%02X\r".format(status).also { status = 0 }
        else -> if (command.startsWith("t")) transmit(command) else "\u0007"
    }

    /** Like bus_stats_steady: the car's messages have kept coming, none more than 1 s apart, for [ms]. */
    private fun carHeardFor(ms: Long): Boolean {
        if (ms <= 0) return true
        val t = now()
        return lastCarAt >= 0 && t - lastCarAt <= STEADY_GAP_MS && t - runStartAt >= ms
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
        // the bytes after the payload are zero
        if (request == null || bytes.drop(1 + bytes[0]).any { it != 0 }) return "\u0007"
        // like heard_t: a physical request to an id the car is heard using, or to a reply id that is pending, is
        // refused; 0x7DF always passes
        val at = now()
        if (id != BROADCAST && (heard.get(id) || isPending(id, at))) return "\u0007"
        val replyIds = if (id == BROADCAST) ENGINE_REPLIES else id + 8..id + 8
        for (r in replyIds) pending.getOrPut(r) { ArrayList() } += Wait(at + REPLY_WINDOW_MS, named = id != BROADCAST)
        due += Due(at, seq++, command + "\r", false)
        car?.invoke(request)?.forEach { due += Due(at + it.tMs, seq++, it.text + "\r", true) }
        return "z\r"
    }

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
        val t = now()
        while (due.isNotEmpty() && due.peek().at <= t) {
            val d = due.poll()
            if (silent) continue
            text.append(d.text)
            if (!d.heard) continue
            val id = d.text.substring(1, 4).toIntOrNull(16) ?: continue
            replyFrame(id, d.text.trimEnd('\r'), d.at)?.let(text::append)
            hear(d.text, t)
        }
        if (lines.isEmpty()) { if (text.isNotEmpty()) reply(text.toString()); return }
        val dueTime = ((t - startedAt) * speed.toDouble()).toLong()
        while (next < lines.size && lap * lapMs + lines[next].tMs <= dueTime) {
            if (!silent) { text.append(lines[next].text).append('\r'); hear(lines[next].text, t) }
            if (++next == lines.size && loop) { next = 0; lap++ }
        }
        if (text.isNotEmpty()) reply(text.toString())
    }

    override fun close() { gone = true }

    private companion object {
        /** firmware/core/can_ids.h: how long a reply may take to start, and how long after a "please wait". */
        const val REPLY_WINDOW_MS = 1_500L
        const val PLEASE_WAIT_MS = 5_500L
        /** firmware/core/bus_stats.h: how long the car must have been heard, with no gap over 1 s, before `O` is taken. */
        const val OPEN_AFTER_MS = 3_000L
        const val STEADY_GAP_MS = 1_000L
        const val BROADCAST = 0x7DF
        /** The OBD reply ids a broadcast may be answered on, 0x7DF + 9 to + 16 (ISO 15765-4). */
        val ENGINE_REPLIES = BROADCAST + 9..BROADCAST + 16
    }
}
