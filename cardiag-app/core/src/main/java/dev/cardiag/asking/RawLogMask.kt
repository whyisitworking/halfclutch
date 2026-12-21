package dev.cardiag.asking

import java.io.OutputStream

/** Splits what is written into it into lines (without their '\n') and hands each, numbered from 0, to [line]. */
internal abstract class LineSink : OutputStream() {
    private var buf = ByteArray(256)
    private var len = 0
    private var n = 0

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, count: Int) {
        var start = off
        for (i in off until off + count) if (b[i] == NL) {
            append(b, start, i - start)
            emit(true)
            start = i + 1
        }
        append(b, start, off + count - start)
    }

    private fun append(b: ByteArray, off: Int, c: Int) {
        if (c <= 0) return
        if (len + c > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + c))
        System.arraycopy(b, off, buf, len, c)
        len += c
    }

    private fun emit(terminated: Boolean) {
        line(n++, buf, len, terminated)
        len = 0
    }

    /** Hands over a last line that had no newline. Does not close anything. */
    fun finish() { if (len > 0) emit(false) }

    abstract fun line(n: Int, buf: ByteArray, len: Int, terminated: Boolean)

    private companion object { const val NL = '\n'.code.toByte() }
}

/** One CAN frame read from a log line: [key] is its id (29-bit ids are told apart), data in [data], hex digits from [dataAt]. */
internal class LogFrame {
    var key = 0L
    var length = 0
    var dataAt = 0
    val data = ByteArray(8)

    fun parse(buf: ByteArray, len: Int): Boolean {
        if (len == 0 || buf[0] == '#'.code.toByte()) return false
        var s = 0
        while (s < len && buf[s] != ' '.code.toByte()) s++
        if (s + 2 >= len) return false
        val wide = buf[s + 1] == 'T'.code.toByte()
        if (!wide && buf[s + 1] != 't'.code.toByte()) return false
        val idDigits = if (wide) 8 else 3
        var id = 0L
        for (i in 0 until idDigits) {
            val d = digit(buf, s + 2 + i, len)
            if (d < 0) return false
            id = id * 16 + d
        }
        val l = digit(buf, s + 2 + idDigits, len)
        if (l < 0 || l > 8) return false
        val at = s + 3 + idDigits
        if (at + 2 * l > len) return false
        for (k in 0 until l) {
            val hi = digit(buf, at + 2 * k, len)
            val lo = digit(buf, at + 2 * k + 1, len)
            if (hi < 0 || lo < 0) return false
            data[k] = (hi * 16 + lo).toByte()
        }
        key = if (wide) id or WIDE else id
        length = l
        dataAt = at
        return true
    }

    private fun digit(b: ByteArray, i: Int, len: Int) = if (i < len) Character.digit((b[i].toInt() and 0xFF).toChar(), 16) else -1

    private companion object { const val WIDE = 1L shl 40 }
}

/** The (line, hex position) of every data byte to blank. */
internal class Plan {
    private val map = HashMap<Int, ArrayList<Int>>()
    fun add(line: Int, hexAt: Int) { map.getOrPut(line) { ArrayList(4) }.add(hexAt) }
    fun at(line: Int): List<Int>? = if (map.isEmpty()) null else map[line]
    val isEmpty: Boolean get() = map.isEmpty()
}

/**
 * Pass one over a raw log. With no VIN it looks for one in the replies (and stops at the first); with some it
 * plans which data bytes to blank, and with [others] also keeps every other VIN its replies hold. Memory is that of the
 * replies open at once, each capped at what its first frame declared.
 */
internal class RawScan(private val vins: List<ByteArray>?, private val others: Boolean = false) : LineSink() {
    /** With [others], every different VIN found that is not one of [vins], at most [MAX_VINS]. */
    val found = ArrayList<ByteArray>()
    val plan = Plan()
    private val frame = LogFrame()
    private val convs = HashMap<Long, Conv>()
    private val hit = BooleanArray(8)

    class Found(val vin: ByteArray) : RuntimeException(null, null, false, false)

    private class Conv {
        var bytes = ByteArray(16); var lines = IntArray(16); var offs = IntArray(16)
        var size = 0; var cap = 0; var expect = 0; var active = false
        fun start(cap: Int) { size = 0; this.cap = cap; expect = 1; active = true }
        fun add(b: Byte, line: Int, off: Int) {
            if (size == bytes.size) { bytes = bytes.copyOf(size * 2); lines = lines.copyOf(size * 2); offs = offs.copyOf(size * 2) }
            bytes[size] = b; lines[size] = line; offs[size] = off; size++
        }
    }

    override fun line(n: Int, buf: ByteArray, len: Int, terminated: Boolean) {
        if (!frame.parse(buf, len)) return
        val l = frame.length
        if (vins != null && l >= VinMask.MIN_RUN) {
            java.util.Arrays.fill(hit, false)
            for (vin in vins) VinMask.runs(frame.data, l, vin, hit)
            for (k in 0 until l) if (hit[k]) plan.add(n, frame.dataAt + 2 * k)
        }
        if (l < 1) return
        val b0 = frame.data[0].toInt() and 0xFF
        when (b0 shr 4) {
            0 -> flush(frame.key)
            1 -> {
                flush(frame.key)
                if (l < 2) return
                val d = ((b0 and 0x0F) shl 8) or (frame.data[1].toInt() and 0xFF)
                if (d < 8) return
                val c = convs.getOrPut(frame.key) { Conv() }
                c.start(minOf(d, MAX_REPLY))
                for (k in 2 until l) if (c.size < c.cap) c.add(frame.data[k], n, frame.dataAt + 2 * k)
            }
            2 -> {
                val c = convs[frame.key]?.takeIf { it.active } ?: return
                if ((b0 and 0x0F) != c.expect) { flush(frame.key); return }
                c.expect = (c.expect + 1) and 0x0F
                for (k in 1 until l) if (c.size < c.cap) c.add(frame.data[k], n, frame.dataAt + 2 * k)
            }
        }
    }

    private fun flush(key: Long) {
        val c = convs[key] ?: return
        if (c.size > 0) {
            if (vins == null) VinMask.vinIn(c.bytes, c.size)?.let { throw Found(it) }
            else {
                if (others) VinMask.vinIn(c.bytes, c.size)?.let { v ->
                    if (found.size < MAX_VINS && found.none { it.contentEquals(v) } && vins.none { it.contentEquals(v) }) found.add(v)
                }
                val h = BooleanArray(c.size)
                for (vin in vins) VinMask.runs(c.bytes, c.size, vin, h)
                for (i in 0 until c.size) if (h[i]) plan.add(c.lines[i], c.offs[i])
            }
        }
        c.size = 0
        c.active = false
    }

    /** Settles the replies still open when the log ends. */
    fun end() { finish(); for (key in convs.keys.toList()) flush(key) }

    private companion object { const val MAX_REPLY = 4095; const val MAX_VINS = 16 }
}

/** Pass two: copies the log, writing 'X' (58) over the planned data bytes. */
internal class RawRewrite(private val plan: Plan, private val to: OutputStream) : LineSink() {
    override fun line(n: Int, buf: ByteArray, len: Int, terminated: Boolean) {
        plan.at(n)?.forEach { buf[it] = '5'.code.toByte(); buf[it + 1] = '8'.code.toByte() }
        to.write(buf, 0, len)
        if (terminated) to.write('\n'.code)
    }
}

internal object RawLogMask {
    fun find(source: (OutputStream) -> Unit): ByteArray? {
        val scan = RawScan(null)
        return try { source(scan); scan.end(); null } catch (f: RawScan.Found) { f.vin }
    }

    fun mask(source: (OutputStream) -> Unit, vins: List<ByteArray>, to: OutputStream) = rewrite(source, plan(source, vins).plan, to)

    fun prepare(source: (OutputStream) -> Unit, known: List<ByteArray>): MaskedRawLog {
        val scan = plan(source, known, others = true)
        if (scan.found.isEmpty()) return MaskedRawLog(source, known, scan.plan)
        // a VIN not known before: every line is planned again, with it
        val all = known + scan.found
        return MaskedRawLog(source, all, plan(source, all).plan)
    }

    private fun plan(source: (OutputStream) -> Unit, vins: List<ByteArray>, others: Boolean = false) = RawScan(vins, others).also { source(it); it.end() }

    fun rewrite(source: (OutputStream) -> Unit, plan: Plan, to: OutputStream) {
        // nothing to blank: the log goes as it is, without being split into lines
        if (plan.isEmpty) { source(to); return }
        val out = RawRewrite(plan, to)
        source(out)
        out.finish()
    }
}

/** A raw log read once and planned: [vins] are every VIN that [writeTo] blanks in it. */
class MaskedRawLog internal constructor(private val source: (OutputStream) -> Unit, val vins: List<ByteArray>, private val plan: Plan) {
    /** Copies the log, a pass of its own, with [vins] blanked. */
    fun writeTo(to: OutputStream) = RawLogMask.rewrite(source, plan, to)
}
