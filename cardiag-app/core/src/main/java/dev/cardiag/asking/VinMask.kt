package dev.cardiag.asking

/**
 * Finds the car's VIN in the answers of a scan and blanks it (every character becomes 'X') wherever it was
 * kept, so that nothing shared names the car. A VIN is the 17 ASCII bytes of a 09 02 reply (`49 02 <count> <vin>`,
 * the count byte is absent on some modules) or of a KWP 1A 90 reply (`5A 90 <vin>`).
 */
object VinMask {
    private const val LENGTH = 17
    private const val X: Byte = 0x58

    /** The VIN from the first ANSWERED reply that holds 17 plausible characters, or null. */
    fun find(answers: List<Answer>): ByteArray? {
        for (a in answers) {
            if (a.outcome != Outcome.ANSWERED) continue
            val b = a.bytes
            val starts = when {
                b.size >= 2 && b[0] == 0x49.toByte() && b[1] == 0x02.toByte() -> intArrayOf(3, 2)
                b.size >= 2 && b[0] == 0x5A.toByte() && b[1] == 0x90.toByte() -> intArrayOf(2)
                else -> continue
            }
            for (s in starts) if (b.size >= s + LENGTH) {
                val vin = b.copyOfRange(s, s + LENGTH)
                if (vin.all(::plausible)) return vin
            }
        }
        return null
    }

    private fun plausible(c: Byte): Boolean {
        val ch = c.toInt().toChar()
        return (ch in 'A'..'Z' && ch != 'I' && ch != 'O' && ch != 'Q') || ch in '0'..'9'
    }

    /** [bytes] with every occurrence of [vin] replaced by 'X's. */
    fun mask(bytes: ByteArray, vin: ByteArray): ByteArray {
        val out = bytes.clone()
        var i = 0
        while (i + vin.size <= bytes.size) {
            if (matches(bytes, i, vin)) { for (k in vin.indices) out[i + k] = X; i += vin.size } else i++
        }
        return out
    }

    private fun matches(b: ByteArray, at: Int, vin: ByteArray): Boolean {
        for (k in vin.indices) if (b[at + k] != vin[k]) return false
        return true
    }

    /**
     * results.csv or results-set-aside.csv text with the VIN blanked in the bytes column (the seventh, hex).
     * Rows that are not in the file's format are kept as they are.
     */
    fun maskCsv(csv: ByteArray, vin: ByteArray): ByteArray {
        val out = StringBuilder()
        val text = String(csv, Charsets.ISO_8859_1)
        var start = 0
        while (start < text.length) {
            var end = text.indexOf('\n', start)
            val hasNewline = end >= 0
            if (!hasNewline) end = text.length
            out.append(maskRow(text.substring(start, end), vin))
            if (hasNewline) out.append('\n')
            start = end + 1
        }
        return out.toString().toByteArray(Charsets.ISO_8859_1)
    }

    private fun maskRow(row: String, vin: ByteArray): String {
        val f = row.split(',').toMutableList()
        if (f.size != 8) return row
        val bytes = unhex(f[6]) ?: return row
        val masked = mask(bytes, vin)
        if (masked.contentEquals(bytes)) return row
        f[6] = masked.joinToString("") { "%02X".format(it) }
        return f.joinToString(",")
    }

    private fun unhex(s: String): ByteArray? =
        if (s.length % 2 != 0 || !s.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }) null
        else ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    /**
     * The raw log (lines `<t_ms> t<III><L><hex>`, `#` header lines) with the VIN blanked. Replies are put back
     * together per id (any 0x700..0x7FF), since a VIN spans a first frame and consecutive frames; the data bytes
     * of the frames that held it are rewritten in place, so every line keeps its layout.
     */
    fun maskRawLog(log: ByteArray, vin: ByteArray): ByteArray {
        val text = String(log, Charsets.ISO_8859_1)
        val lines = text.split('\n').map { StringBuilder(it) }
        val conversations = HashMap<Int, Conversation>()
        for ((n, line) in lines.withIndex()) {
            val frame = Frame.parse(line) ?: continue
            if (frame.id !in 0x700..0x7FF || frame.length < 1) continue
            val kind = frame.byte(0) shr 4
            val skip = when (kind) { 0 -> 1; 1 -> 2; 2 -> 1; else -> continue }
            if (kind != 2) conversations.remove(frame.id)?.blank(lines, vin)
            val c = if (kind == 2) conversations[frame.id] ?: continue else Conversation().also { conversations[frame.id] = it }
            // a single frame carries its own length; first and consecutive frames carry all they have room for
            val upto = if (kind == 0) minOf(frame.length, 1 + (frame.byte(0) and 0x0F)) else frame.length
            for (k in skip until upto) c.add(frame.byte(k), n, frame.hexAt(k))
        }
        for (c in conversations.values) c.blank(lines, vin)
        return lines.joinToString("\n").toByteArray(Charsets.ISO_8859_1)
    }

    /** One reply's payload bytes, each with where its two hex digits sit in the log. */
    private class Conversation {
        private val data = ArrayList<Byte>()
        private val lineOf = ArrayList<Int>()
        private val hexOf = ArrayList<Int>()

        fun add(b: Int, line: Int, hex: Int) { data.add(b.toByte()); lineOf.add(line); hexOf.add(hex) }

        fun blank(lines: List<StringBuilder>, vin: ByteArray) {
            val bytes = data.toByteArray()
            var i = 0
            while (i + vin.size <= bytes.size) {
                if (matches(bytes, i, vin)) {
                    for (k in vin.indices) { val l = lines[lineOf[i + k]]; l[hexOf[i + k]] = '5'; l[hexOf[i + k] + 1] = '8' }
                    i += vin.size
                } else i++
            }
        }
    }

    /** A `t<III><L><hex>` frame inside one log line; [start] is where the 't' is. */
    private class Frame(val id: Int, val length: Int, private val dataAt: Int, private val line: CharSequence) {
        fun hexAt(k: Int) = dataAt + 2 * k
        fun byte(k: Int): Int = line.substring(hexAt(k), hexAt(k) + 2).toInt(16)

        companion object {
            fun parse(line: StringBuilder): Frame? {
                val t = line.indexOf(" t")
                if (t < 0 || line.isNotEmpty() && line[0] == '#') return null
                val s = t + 1
                if (line.length < s + 5) return null
                val id = line.substring(s + 1, s + 4).toIntOrNull(16) ?: return null
                val len = line.substring(s + 4, s + 5).toIntOrNull(16) ?: return null
                val dataAt = s + 5
                if (len > 8 || line.length < dataAt + 2 * len) return null
                val hex = line.substring(dataAt, dataAt + 2 * len)
                if (!hex.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }) return null
                return Frame(id, len, dataAt, line)
            }
        }
    }
}
