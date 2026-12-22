package dev.cardiag.files

import dev.cardiag.board.TimedLine
import java.io.InputStream
import java.io.OutputStream

/**
 * The raw log's lines, as this app and tools/canlog.py write them: header lines that start with '#', then one line
 * "<ms> <frame>" for each message, ms in 1 to 18 decimal digits and the frame as the board sent it ("t" and a 3-digit
 * id, or "T" and an 8-digit one, the length digit, the data). A line cut off by a crash has no newline and is not a
 * message. Every reader and writer of the format goes through here.
 */
object Canlog {
    /** Every message line of a whole log, in order. */
    fun read(input: InputStream): List<TimedLine> {
        val lines = ArrayList<TimedLine>()
        val chunk = ByteArray(BUFFER)
        var row = ByteArray(256)
        var length = 0
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            for (i in 0 until n) {
                val b = chunk[i]
                if (b == NEWLINE) {
                    val at = textAt(row, length)
                    if (at >= 0) lines += TimedLine(timeOf(row, at), String(row, at, length - at, Charsets.ISO_8859_1))
                    length = 0
                    continue
                }
                if (length == row.size) row = row.copyOf(length * 2)
                row[length++] = b
            }
        }
        return lines
    }

    /** Where the frame starts in a line of [length] bytes, after its time and one space; -1 for any other line. */
    internal fun textAt(row: ByteArray, length: Int): Int {
        var i = 0
        while (i < length && row[i] in DIGITS) i++
        return if (i in 1..MOST_DIGITS && i < length && row[i] == SPACE) i + 1 else -1
    }

    /** The time of a message line whose frame starts at [textAt]. */
    internal fun timeOf(row: ByteArray, textAt: Int): Long {
        var t = 0L
        for (i in 0 until textAt - 1) t = t * 10 + (row[i] - ZERO)
        return t
    }

    /** The id of the frame at [from], [length] bytes long: 3 hex digits after a t, or 8 after a T, then at least the length digit; else -1. */
    internal fun idAt(row: ByteArray, from: Int, length: Int): Int {
        if (length < 1) return -1
        val digits = when (row[from].toInt()) { 't'.code -> 3; 'T'.code -> 8; else -> return -1 }
        if (length < digits + 2) return -1
        var id = 0
        for (i in from + 1..from + digits) id = (id shl 4) or Character.digit(row[i].toInt(), 16).also { if (it < 0) return -1 }
        return id
    }

    /** The first line of every raw part. */
    internal fun header(startedAtMs: Long, port: String) = "# start_epoch_ms=$startedAtMs port=$port\n".toByteArray(Charsets.US_ASCII)

    /** When the log began, from a [header] line of [length] bytes; null for any other line. */
    internal fun startOf(row: ByteArray, length: Int): Long? {
        if (length == 0 || row[0] != '#'.code.toByte()) return null
        return String(row, 0, length, Charsets.US_ASCII).substringAfter("start_epoch_ms=").substringBefore(' ').toLongOrNull()
    }

    /** Writes one message line: [tMs], a space, the [length] bytes of [row] from [from], a newline. [scratch] as for [writeDecimal]. */
    internal fun write(out: OutputStream, tMs: Long, row: ByteArray, from: Int, length: Int, scratch: ByteArray) {
        out.writeDecimal(tMs, scratch)
        out.write(SPACE.toInt())
        out.write(row, from, length)
        out.write(NEWLINE.toInt())
    }

    private const val MOST_DIGITS = 18
    private const val ZERO = '0'.code.toByte()
    private const val SPACE = ' '.code.toByte()
    private val DIGITS = '0'.code.toByte()..'9'.code.toByte()
}
