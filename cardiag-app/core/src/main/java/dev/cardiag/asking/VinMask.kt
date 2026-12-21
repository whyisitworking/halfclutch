package dev.cardiag.asking

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Finds the car's VIN in the answers of a scan and blanks it (every character becomes 'X') wherever it was
 * kept, so that nothing shared names the car. A VIN is the 17 ASCII bytes of a 09 02 reply (`49 02 <count> <vin>`,
 * the count byte is absent on some modules), of a KWP 1A 90 reply (`5A 90 <vin>`) or of a UDS 22 F190 reply
 * (`62 F1 90 <vin>`, asked by D52's sweep). A scan share masks every different VIN it holds. Besides whole VINs,
 * any run of [MIN_RUN] or more bytes equal to a piece of a VIN is blanked, so that a
 * reply cut short or missing a frame leaks no more than a few characters. All of it streams: nothing here holds a
 * whole log.
 */
object VinMask {
    private const val LENGTH = 17
    internal const val MIN_RUN = 6
    private const val X: Byte = 0x58

    /** The VIN from the first ANSWERED reply that holds 17 plausible characters, or null. */
    fun find(answers: List<Answer>): ByteArray? {
        for (a in answers) vinOf(a)?.let { return it }
        return null
    }

    /** The VIN in one answer, if it is ANSWERED and holds one. */
    fun vinOf(a: Answer): ByteArray? = if (a.outcome == Outcome.ANSWERED) vinIn(a.bytes, a.bytes.size) else null

    /** The VIN at the start of a reply payload `b[0 until n]` (09 02, 1A 90 or 22 F190 positive reply), or null. */
    fun vinIn(b: ByteArray, n: Int): ByteArray? {
        if (n < 2) return null
        val starts = when {
            b[0] == 0x49.toByte() && b[1] == 0x02.toByte() -> intArrayOf(3, 2)
            b[0] == 0x5A.toByte() && b[1] == 0x90.toByte() -> intArrayOf(2)
            n >= 3 && b[0] == 0x62.toByte() && b[1] == 0xF1.toByte() && b[2] == 0x90.toByte() -> intArrayOf(3)
            else -> return null
        }
        for (s in starts) if (n >= s + LENGTH) {
            val vin = b.copyOfRange(s, s + LENGTH)
            if (vin.all(::plausible)) return vin
        }
        return null
    }

    /** True if [b] is exactly 17 plausible VIN characters. */
    fun isVin(b: ByteArray): Boolean = b.size == LENGTH && b.all(::plausible)

    private fun plausible(c: Byte): Boolean {
        val ch = (c.toInt() and 0xFF).toChar()
        return (ch in 'A'..'Z' && ch != 'I' && ch != 'O' && ch != 'Q') || ch in '0'..'9'
    }

    /** [bytes] with every run of [MIN_RUN] or more bytes that equals a piece of [vin] replaced by 'X's. */
    fun mask(bytes: ByteArray, vin: ByteArray): ByteArray = mask(bytes, listOf(vin))

    /** Like the above, for every one of [vins]. */
    fun mask(bytes: ByteArray, vins: List<ByteArray>): ByteArray {
        val out = bytes.clone()
        val hit = BooleanArray(bytes.size)
        for (vin in vins) runs(bytes, bytes.size, vin, hit)
        for (i in out.indices) if (hit[i]) out[i] = X
        return out
    }

    /** Sets hit[i] for every byte of `b[0 until n]` inside a run of [MIN_RUN]+ bytes equal to a substring of [vin]. */
    internal fun runs(b: ByteArray, n: Int, vin: ByteArray, hit: BooleanArray) {
        for (i in 0..n - MIN_RUN) {
            val c = b[i]
            var j = 0
            while (j <= vin.size - MIN_RUN) {
                if (vin[j] == c) {
                    var l = 1
                    while (i + l < n && j + l < vin.size && b[i + l] == vin[j + l]) l++
                    if (l >= MIN_RUN) for (k in i until i + l) hit[k] = true
                }
                j++
            }
        }
    }

    /**
     * results.csv or results-set-aside.csv with the VIN blanked in the bytes column (the seventh, hex), row by row.
     * Rows that are not in the file's format are kept as they are.
     */
    fun maskCsv(input: InputStream, out: OutputStream, vin: ByteArray) = maskCsv(input, out, listOf(vin))

    /** Like the above, with every one of [vins] blanked. */
    fun maskCsv(input: InputStream, out: OutputStream, vins: List<ByteArray>) {
        input.bufferedReader(Charsets.ISO_8859_1).forEachLine { row ->
            out.write(maskRow(row, vins).toByteArray(Charsets.ISO_8859_1))
            out.write('\n'.code)
        }
    }

    fun maskCsv(csv: ByteArray, vin: ByteArray): ByteArray = ByteArrayOutputStream().also { maskCsv(csv.inputStream(), it, vin) }.toByteArray()

    /**
     * A whole row (eight fields) has its bytes column masked. Any other row is a half-written one, whose fields
     * cannot be told apart, so every field that is all hex digits is masked on its even-length prefix (a lone last
     * nibble is kept as it is: it cannot hold a character).
     */
    private fun maskRow(row: String, vin: List<ByteArray>): String {
        val f = row.split(',').toMutableList()
        val whole = f.size == 8 && unhex(f[6]) != null
        for (i in f.indices) if (!whole || i == 6) f[i] = maskHex(f[i], vin)
        return f.joinToString(",")
    }

    private fun maskHex(field: String, vin: List<ByteArray>): String {
        val even = field.length - field.length % 2
        if (even < 2) return field
        val bytes = unhex(field.substring(0, even)) ?: return field
        val masked = mask(bytes, vin)
        if (masked.contentEquals(bytes)) return field
        return buildString { for (b in masked) append("%02X".format(b)); append(field, even, field.length) }
    }

    /**
     * The VIN of the first 09 02 / 1A 90 reply in a raw log (lines `<t_ms> t<III><L><hex>` or `T<8 hex id>…`, `#` header
     * lines), or null. [source] writes the log into the stream it is given; it is read as it goes, and stops early.
     */
    fun findInRawLog(source: (OutputStream) -> Unit): ByteArray? = RawLogMask.find(source)

    /**
     * Reads a raw log once, planning where each of [known] is blanked and finding every other VIN in its replies (at most
     * 16 more, planned in one more pass only if there is one). The result's [MaskedRawLog.vins] are all of them, and its
     * [MaskedRawLog.writeTo] copies the log with them blanked, so no line is written before every VIN is known.
     */
    fun prepareRawLog(source: (OutputStream) -> Unit, known: List<ByteArray>): MaskedRawLog = RawLogMask.prepare(source, known)

    /**
     * Copies the raw log from [source] to [to] with the VIN blanked, in two streaming passes ([source] is called
     * twice). Replies are put back together per id, whatever the id, so a VIN spread over a first frame and
     * consecutive frames is found; the data hex of the affected frames is rewritten in place and every line keeps its layout.
     */
    fun maskRawLog(source: (OutputStream) -> Unit, vin: ByteArray, to: OutputStream) = RawLogMask.mask(source, listOf(vin), to)

    /** Like the above, with every one of [vins] blanked in the same two passes. */
    fun maskRawLog(source: (OutputStream) -> Unit, vins: List<ByteArray>, to: OutputStream) = RawLogMask.mask(source, vins, to)

    fun maskRawLog(log: ByteArray, vin: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> maskRawLog({ it.write(log) }, vin, out) }.toByteArray()
}

/** The bytes of hex text, or null if it is not whole bytes of hex digits. */
internal fun unhex(s: String): ByteArray? {
    if (s.length % 2 != 0) return null
    val out = ByteArray(s.length / 2)
    for (i in out.indices) {
        val hi = Character.digit(s[2 * i], 16)
        val lo = Character.digit(s[2 * i + 1], 16)
        if (hi < 0 || lo < 0) return null
        out[i] = (hi * 16 + lo).toByte()
    }
    return out
}
