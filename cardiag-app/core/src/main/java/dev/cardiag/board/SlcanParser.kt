package dev.cardiag.board

/** Hears what the board says. */
interface BoardListener {
    /** [data] and [line] are reused after this returns; copy what you keep. [line] excludes the CR. */
    fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int)

    /** Any other line, such as "NCDG1", "V1011" or "F01". A bare CR gives "". */
    fun onReply(text: String)

    /** The board refused a command (BEL). */
    fun onRefused()

    /** A line arrived broken and was dropped. */
    fun onDamaged()
}

/**
 * Splits the board's byte stream into CAN frames and replies (SLCAN, firmware/core/slcan.c).
 * Reads may break a line anywhere. Damaged lines are dropped and reported. Frames allocate nothing.
 */
class SlcanParser(private val listener: BoardListener) {
    private val line = ByteArray(64)
    private val data = ByteArray(8)
    private var length = 0
    private var tooLong = false

    fun feed(bytes: ByteArray, count: Int) {
        for (i in 0 until count) {
            when (val b = bytes[i]) {
                BELL -> { listener.onRefused(); reset() }
                CR -> { if (tooLong || !endOfLine()) listener.onDamaged(); reset() }
                else -> if (length < line.size) line[length++] = b else tooLong = true
            }
        }
    }

    private fun reset() {
        length = 0
        tooLong = false
    }

    /** False if the line is damaged. */
    private fun endOfLine(): Boolean = when (if (length == 0) 0 else line[0].toInt()) {
        't'.code -> frame(idDigits = 3)
        'T'.code -> frame(idDigits = 8)
        else -> { listener.onReply(String(line, 0, length, Charsets.US_ASCII)); true }
    }

    private fun frame(idDigits: Int): Boolean {
        if (length < 2 + idDigits) return false
        var id = 0
        for (i in 1..idDigits) id = (id shl 4) or digit(i).also { if (it < 0) return false }
        val count = line[1 + idDigits] - '0'.code.toByte()
        val start = 2 + idDigits
        if (count !in 0..8 || length != start + 2 * count) return false
        for (i in 0 until count) {
            val high = digit(start + 2 * i)
            val low = digit(start + 2 * i + 1)
            if (high < 0 || low < 0) return false
            data[i] = ((high shl 4) or low).toByte()
        }
        listener.onFrame(id, data, count, line, length)
        return true
    }

    private fun digit(at: Int): Int = when (val c = line[at].toInt()) {
        in 48..57 -> c - 48
        in 65..70 -> c - 55
        in 97..102 -> c - 87
        else -> -1
    }

    private companion object {
        const val BELL: Byte = 7
        const val CR: Byte = 13
    }
}
