package dev.cardiag.scan

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import dev.cardiag.asking.VinMask
import dev.cardiag.asking.unhex
import dev.cardiag.files.BUFFER
import dev.cardiag.files.Canlog
import dev.cardiag.files.NEWLINE
import dev.cardiag.files.RawFile
import dev.cardiag.files.newRawPart
import dev.cardiag.files.rawParts
import dev.cardiag.files.readRawPart
import dev.cardiag.files.storedJson
import dev.cardiag.files.writeAtomic
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * The files of one scan: scan.json, results.csv (one row per answer), and raw-0.log.gz (then raw-1
 * and so on after each reopening; see [newRawPart]).
 */
internal class ScanFolder(val path: File) {
    val infoFile = File(path, "scan.json")
    val resultsFile = File(path, "results.csv")
    /** Rows a resumed scan could not place, kept byte for byte (see [setAside]). */
    val asideFile = File(path, "results-set-aside.csv")
    /** The VIN found in the scan, or "none"; never shared. Written once the scan is done or paused (see [ScanStore.knownVins]). */
    val vinFile = File(path, "vin.txt")

    fun readInfo(): ScanInfo? = try {
        storedJson.decodeFromString<ScanInfo>(infoFile.readText())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun writeInfo(info: ScanInfo) = writeAtomic(infoFile, storedJson.encodeToString(info).toByteArray())

    fun newRaw(info: ScanInfo): RawFile = newRawPart(path, Canlog.header(info.startedAtMs, "usb"))

    /**
     * Opens results.csv for appending. A last row a crash cut short (no newline) is cut away first,
     * so that the next row cannot join onto it. Only the file's tail is read.
     */
    fun openResults(): FileOutputStream {
        if (resultsFile.exists()) RandomAccessFile(resultsFile, "rw").use { f ->
            val size = f.length()
            val chunk = ByteArray(4096)
            var keep = 0L
            var at = size
            search@ while (at > 0) {
                val n = minOf(chunk.size.toLong(), at).toInt()
                at -= n
                f.seek(at)
                f.readFully(chunk, 0, n)
                for (i in n - 1 downTo 0) if (chunk[i] == NEWLINE) { keep = at + i + 1; break@search }
            }
            if (keep < size) f.setLength(keep)
        }
        val out = FileOutputStream(resultsFile, true)
        if (resultsFile.length() == 0L) out.write((HEADER + "\n").toByteArray())
        return out
    }

    /**
     * Keeps the first [keep] rows of results.csv and moves every byte after them, a half row included, to the end of
     * results-set-aside.csv (header first when it is new). The cut is found by parsing: it falls after the last of the
     * first [keep] rows that rebuild, never inside one. The side file is written and synced before results.csv is cut,
     * so a crash between the two can repeat rows there but never lose one. Returns the rows moved, a half row counted.
     */
    fun setAside(keep: Int): Int {
        if (!resultsFile.exists()) return 0
        var at = -1L // after the header, then after each row kept
        var kept = 0
        eachRow(resultsFile) { row, end ->
            when {
                at < 0 -> { at = end; true }
                kept < keep && answerOf(row) != null -> { at = end; kept++; true }
                else -> false
            }
        }
        if (at < 0) return 0
        var moved = 0
        var last = NEWLINE
        RandomAccessFile(resultsFile, "r").use { f ->
            if (at == f.length()) return 0
            FileOutputStream(asideFile, true).use { out ->
                if (asideFile.length() == 0L) out.write((HEADER + "\n").toByteArray())
                f.seek(at)
                val chunk = ByteArray(BUFFER)
                while (true) {
                    val n = f.read(chunk)
                    if (n < 0) break
                    out.write(chunk, 0, n)
                    for (i in 0 until n) if (chunk[i] == NEWLINE) moved++
                    if (n > 0) last = chunk[n - 1]
                }
                if (last != NEWLINE) out.write('\n'.code)
                out.fd.sync()
            }
        }
        FileOutputStream(resultsFile, true).use { it.channel.truncate(at); it.fd.sync() }
        return moved + if (last != NEWLINE) 1 else 0
    }

    /** The whole rows that rebuild into answers, in the order written, up to the first one that does not. */
    fun readAnswers(): List<Answer> = buildList { eachAnswer(::add) }

    /** Like [readAnswers], one at a time as they are read, so that the answers are never all held at once. */
    fun eachAnswer(each: (Answer) -> Unit) {
        if (!resultsFile.exists()) return
        var header = true
        eachRow(resultsFile) { row, _ ->
            if (header) { header = false; return@eachRow true }
            // stops at the first row that does not rebuild, so that a resume never goes past a hole and asks again
            val answer = if (row.isEmpty()) null else answerOf(row)
            answer?.let(each)
            answer != null
        }
    }

    /**
     * Hands each whole row of [file], header included, and the offset just after its newline, until [each] says stop.
     * A last row without its newline was cut short and is not handed over.
     */
    private fun eachRow(file: File, each: (row: String, end: Long) -> Boolean) {
        val chunk = ByteArray(BUFFER)
        var row = ByteArray(256)
        var length = 0
        var offset = 0L
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(chunk)
                if (n < 0) return
                for (i in 0 until n) {
                    val b = chunk[i]
                    if (b != NEWLINE) {
                        if (length == row.size) row = row.copyOf(length * 2)
                        row[length++] = b
                        continue
                    }
                    val text = String(row, 0, length, Charsets.US_ASCII)
                    length = 0
                    if (!each(text, offset + i + 1)) return
                }
                offset += n
            }
        }
    }

    /**
     * The first VIN in results.csv, else in the side file, read row by row. A row that does not rebuild is skipped,
     * not a stopping place, so that a damaged row hides nothing after it.
     */
    fun findVin(): ByteArray? = findVins(1).firstOrNull()

    /** Every different VIN in results.csv and the side file, in the order found, at most [most]. */
    fun findVins(most: Int = MAX_VINS): List<ByteArray> {
        val found = ArrayList<ByteArray>()
        for (f in listOf(resultsFile, asideFile)) if (f.exists() && found.size < most) {
            f.bufferedReader(Charsets.ISO_8859_1).useLines { rows ->
                for (row in rows) {
                    val v = answerOf(row)?.let(VinMask::vinOf) ?: continue
                    if (found.none { it.contentEquals(v) }) found += v
                    if (found.size >= most) break
                }
            }
        }
        return found
    }

    /**
     * Raw lines as "<t> <text>", pieces joined, with a newline between pieces if one ended without it.
     * A piece cut off by a crash ends where it was cut. Every piece has the header of the scan's start;
     * the times in a later piece go on from the same clock.
     */
    fun copyRaw(to: OutputStream) {
        var last = NEWLINE
        for (part in rawParts(path)) {
            if (last != NEWLINE) { to.write('\n'.code); last = NEWLINE }
            readRawPart(part) { chunk, n ->
                to.write(chunk, 0, n)
                last = chunk[n - 1]
            }
        }
    }

    companion object {
        const val HEADER = "t_ms,module,request,outcome,code,declared,bytes,from"
        /** At most this many different VINs are looked for in one scan, as in a raw log (RawLogMask). */
        const val MAX_VINS = 16

        /** The code is hex, or -1 for a request the board refused ([Answer.REFUSED_BY_BOARD]). See [Outcome.NOT_SENT]. */
        fun rowOf(a: Answer): ByteArray {
            val sb = StringBuilder()
            sb.append(a.atMs).append(',').append("%03X".format(a.request.to)).append(',').append(hex(a.request.payload)).append(',')
            sb.append(a.outcome.name).append(',').append(a.code?.let { if (it < 0) it.toString() else "%02X".format(it) } ?: "").append(',')
            sb.append(a.declared).append(',').append(hex(a.bytes)).append(',')
            sb.append(if (a.from >= 0) "%03X".format(a.from) else "").append('\n')
            return sb.toString().toByteArray(Charsets.US_ASCII)
        }

        private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

        /** Null for a row that does not rebuild. A row written before [Outcome.NOT_SENT], NO_REPLY with code -1, reads as one. */
        fun answerOf(row: String): Answer? = try {
            val f = row.split(',')
            if (f.size != 8) null else {
                val payload = unhex(f[2])
                val bytes = unhex(f[6])
                if (payload == null || bytes == null || payload.isEmpty()) null else {
                    val request = Request.of(f[1].toInt(16), *IntArray(payload.size) { payload[it].toInt() and 0xFF })
                    request?.let {
                        val code = f[4].takeIf(String::isNotEmpty)?.toInt(16)
                        val stored = Outcome.valueOf(f[3])
                        val outcome = if (stored == Outcome.NO_REPLY && code == Answer.REFUSED_BY_BOARD) Outcome.NOT_SENT else stored
                        Answer(it, outcome, code, f[5].toInt(), bytes, f[0].toLong(), f[7].takeIf(String::isNotEmpty)?.toInt(16) ?: -1)
                    }
                }
            }
        } catch (_: IllegalArgumentException) {
            null // also NumberFormatException
        }
    }
}
