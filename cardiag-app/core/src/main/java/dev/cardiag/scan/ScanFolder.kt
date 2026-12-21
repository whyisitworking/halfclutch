package dev.cardiag.scan

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import dev.cardiag.asking.VinMask
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The files of one scan: scan.json, results.csv (one row per answer), and raw-0.log.gz (then raw-1
 * and so on after each reopening, so a cut-off piece is never appended to). The raw log has the
 * format of tools/canlog.py.
 */
internal class ScanFolder(val path: File) {
    val infoFile = File(path, "scan.json")
    val resultsFile = File(path, "results.csv")
    /** Rows a resumed scan could not place, kept byte for byte (see [setAside]). */
    val asideFile = File(path, "results-set-aside.csv")
    /** The VIN found in the scan, or "none"; never shared. Written once the scan is done or paused (see [ScanStore.knownVins]). */
    val vinFile = File(path, "vin.txt")

    fun readInfo(): ScanInfo? = try {
        json.decodeFromString<ScanInfo>(infoFile.readText())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun writeInfo(info: ScanInfo) = writeAtomic(infoFile, json.encodeToString(info).toByteArray())

    fun parts(): List<File> = path.listFiles { f -> f.name.startsWith("raw-") }.orEmpty()
        .sortedBy { it.name.removePrefix("raw-").substringBefore('.').toIntOrNull() ?: 0 }

    fun newRaw(info: ScanInfo): Pair<BufferedOutputStream, FileOutputStream> {
        val file = FileOutputStream(File(path, "raw-${parts().size}.log.gz"))
        val out = BufferedOutputStream(GZIPOutputStream(file, BUFFER, true), BUFFER)
        out.write("# start_epoch_ms=${info.startedAtMs} port=usb\n".toByteArray(Charsets.US_ASCII))
        return out to file
    }

    /**
     * Opens results.csv for appending. A last row a crash cut short (no newline) is cut away first,
     * so that the next row cannot join onto it.
     */
    fun openResults(): FileOutputStream {
        if (resultsFile.exists()) {
            val bytes = resultsFile.readBytes()
            val keep = bytes.lastIndexOf('\n'.code.toByte()) + 1
            if (keep < bytes.size) FileOutputStream(resultsFile, true).channel.use { it.truncate(keep.toLong()) }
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
        val bytes = resultsFile.readBytes()
        var at = bytes.indexOfByte('\n'.code.toByte()) + 1 // after the header
        if (at == 0) return 0
        var kept = 0
        while (kept < keep) {
            val end = bytes.indexOfByte('\n'.code.toByte(), at)
            if (end < 0 || answerOf(String(bytes, at, end - at, Charsets.US_ASCII)) == null) break
            at = end + 1
            kept++
        }
        if (at == bytes.size) return 0
        val rest = bytes.copyOfRange(at, bytes.size)
        FileOutputStream(asideFile, true).use { out ->
            if (asideFile.length() == 0L) out.write((HEADER + "\n").toByteArray())
            out.write(rest)
            if (rest.last() != '\n'.code.toByte()) out.write('\n'.code)
            out.fd.sync()
        }
        FileOutputStream(resultsFile, true).use { it.channel.truncate(at.toLong()); it.fd.sync() }
        return rest.count { it == '\n'.code.toByte() } + if (rest.last() != '\n'.code.toByte()) 1 else 0
    }

    /** The whole rows that rebuild into answers, in the order written, up to the first one that does not. */
    fun readAnswers(): List<Answer> {
        if (!resultsFile.exists()) return emptyList()
        val bytes = resultsFile.readBytes()
        val whole = bytes.lastIndexOf('\n'.code.toByte()) + 1 // a row without its newline was cut short
        // stops at the first row that does not rebuild, so that a resume never goes past a hole and asks again
        return buildList {
            for (row in String(bytes, 0, whole, Charsets.US_ASCII).lineSequence().drop(1)) {
                if (row.isEmpty()) break
                add(answerOf(row) ?: break)
            }
        }
    }

    /**
     * The first VIN in results.csv, else in the side file, read row by row. A row that does not rebuild is skipped,
     * not a stopping place, so that a damaged row hides nothing after it.
     */
    fun findVin(): ByteArray? {
        for (f in listOf(resultsFile, asideFile)) if (f.exists()) {
            val vin = f.bufferedReader(Charsets.ISO_8859_1).useLines { rows ->
                rows.mapNotNull { row -> answerOf(row)?.let(VinMask::vinOf) }.firstOrNull()
            }
            if (vin != null) return vin
        }
        return null
    }

    /**
     * Raw lines as "<t> <text>", pieces joined, with a newline between pieces if one ended without it.
     * A piece cut off by a crash ends where it was cut. Every piece has the header of the scan's start;
     * the times in a later piece go on from the same clock.
     */
    fun copyRaw(to: java.io.OutputStream) {
        val chunk = ByteArray(BUFFER)
        var last = '\n'.code.toByte()
        for (part in parts()) {
            if (last != '\n'.code.toByte()) { to.write('\n'.code); last = '\n'.code.toByte() }
            try {
                GZIPInputStream(part.inputStream(), BUFFER).use { input ->
                    while (true) { val n = input.read(chunk); if (n < 0) break; to.write(chunk, 0, n); last = chunk[n - 1] }
                }
            } catch (_: IOException) {
                // cut off by a crash
            }
        }
    }

    fun writeAtomic(file: File, bytes: ByteArray) {
        val fresh = File(file.parentFile, "${file.name}.new")
        FileOutputStream(fresh).use { it.write(bytes); it.fd.sync() }
        Files.move(fresh.toPath(), file.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
    }

    companion object {
        const val HEADER = "t_ms,module,request,outcome,code,declared,bytes,from"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private const val BUFFER = 64 * 1024

        /** The code is hex, or -1 for a request the board refused and never sent ([Answer.REFUSED_BY_BOARD]). */
        fun rowOf(a: Answer): ByteArray {
            val sb = StringBuilder()
            sb.append(a.atMs).append(',').append("%03X".format(a.request.to)).append(',').append(hex(a.request.payload)).append(',')
            sb.append(a.outcome.name).append(',').append(a.code?.let { if (it < 0) it.toString() else "%02X".format(it) } ?: "").append(',')
            sb.append(a.declared).append(',').append(hex(a.bytes)).append(',')
            sb.append(if (a.from >= 0) "%03X".format(a.from) else "").append('\n')
            return sb.toString().toByteArray(Charsets.US_ASCII)
        }

        private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

        private fun unhex(s: String): ByteArray? =
            if (s.length % 2 != 0) null else try { ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() } } catch (_: NumberFormatException) { null }

        /** Null for a row that does not rebuild. */
        fun answerOf(row: String): Answer? = try {
            val f = row.split(',')
            if (f.size != 8) null else {
                val payload = unhex(f[2])
                val bytes = unhex(f[6])
                if (payload == null || bytes == null || payload.isEmpty()) null else {
                    val request = Request.of(f[1].toInt(16), *IntArray(payload.size) { payload[it].toInt() and 0xFF })
                    request?.let {
                        Answer(it, Outcome.valueOf(f[3]), f[4].takeIf(String::isNotEmpty)?.toInt(16), f[5].toInt(), bytes, f[0].toLong(), f[7].takeIf(String::isNotEmpty)?.toInt(16) ?: -1)
                    }
                }
            }
        } catch (_: IllegalArgumentException) {
            null // also NumberFormatException
        }
    }
}

private fun ByteArray.indexOfByte(b: Byte, from: Int = 0): Int {
    for (i in from until size) if (this[i] == b) return i
    return -1
}
