package dev.cardiag.board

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
    private val version: String = "V1011",
    private val loop: Boolean = true,
    private val wait: (Long) -> Unit = { Thread.sleep(it) },
) : BoardPort {
    /** Every command received, in order, without its CR. */
    val written: MutableList<String> = CopyOnWriteArrayList()

    /** Flags the next "F" reports; reading clears them. */
    @Volatile var status = 0

    @Volatile private var gone = false
    @Volatile private var silent = false
    @Volatile private var hung = false
    private var streaming = false
    private var startedAt = 0L
    private var next = 0
    private var lap = 0L
    private val lapMs = if (lines.isEmpty()) 1L else lines.last().tMs + 1
    private var out = ByteArray(0)
    private var outAt = 0

    fun unplug() { gone = true }

    /** The car goes quiet; the board still answers. */
    fun silence(on: Boolean) { silent = on }

    /** The board itself stops answering, though it is still plugged in. */
    fun hang() { hung = true }

    override fun write(bytes: ByteArray) {
        if (gone) throw IOException("board unplugged")
        String(bytes, Charsets.US_ASCII).split('\r').dropLast(1).forEach { command ->
            written += command
            if (!hung) reply(answer(command))
        }
    }

    private fun answer(command: String): String = when (command) {
        "" -> "\r"
        "L" -> { if (!streaming) { streaming = true; startedAt = now(); next = 0; lap = 0 }; "\r" }
        "C" -> { streaming = false; "\r" }
        "N" -> "NCDG1\r"
        "V" -> "$version\r"
        "F" -> "F%02X\r".format(status).also { status = 0 }
        else -> "\u0007"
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
        if (!streaming || hung || lines.isEmpty()) return
        val due = ((now() - startedAt) * speed.toDouble()).toLong()
        val text = StringBuilder()
        while (next < lines.size && lap * lapMs + lines[next].tMs <= due) {
            if (!silent) text.append(lines[next].text).append('\r')
            if (++next == lines.size && loop) { next = 0; lap++ }
        }
        if (text.isNotEmpty()) reply(text.toString())
    }

    override fun close() { gone = true }
}
