package dev.cardiag.scan

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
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

    /** Keeps only the first [count] rows of results.csv, as one atomic change. */
    fun keepAnswers(count: Int) {
        if (!resultsFile.exists()) return
        val rows = String(resultsFile.readBytes(), Charsets.US_ASCII).split('\n')
        writeAtomic(resultsFile, (rows.take(1 + count).joinToString("\n") + "\n").toByteArray(Charsets.US_ASCII))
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

        fun rowOf(a: Answer): ByteArray {
            val sb = StringBuilder()
            sb.append(a.atMs).append(',').append("%03X".format(a.request.to)).append(',').append(hex(a.request.payload)).append(',')
            sb.append(a.outcome.name).append(',').append(a.code?.let { "%02X".format(it) } ?: "").append(',')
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
