package dev.cardiag.drive

import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The files of one drive, and how each is written: drive.json, raw-0.log.gz (then raw-1 and so on
 * after each pause), marks.jsonl, motion.csv, and words-<time of the mark>.wav for each time the
 * driver spoke. The raw log has the format of tools/canlog.py.
 */
internal class DriveFolder(val path: File) {
    val marksFile = File(path, "marks.jsonl")
    val motionFile = File(path, "motion.csv")
    val infoFile = File(path, "drive.json")
    fun wordsFile(tMs: Long) = File(path, "words-$tMs.wav")

    fun readInfo(): DriveInfo? = try {
        json.decodeFromString<DriveInfo>(infoFile.readText())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null // damaged: it can be rebuilt from the raw log
    }

    fun writeInfo(info: DriveInfo) = write(infoFile, json.encodeToString(info).toByteArray())

    /** Writes a whole file in a single step, so a crash leaves either the old or the new, never half of one. */
    fun write(file: File, bytes: ByteArray) {
        val fresh = File(path, "${file.name}.new")
        FileOutputStream(fresh).use { it.write(bytes); it.fd.sync() }
        Files.move(fresh.toPath(), file.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
    }

    fun readMarks(): List<Mark> {
        if (!marksFile.exists()) return emptyList()
        return marksFile.readLines().mapNotNull { row ->
            try { json.decodeFromString<Mark>(row) } catch (_: SerializationException) { null } // half written in a crash
        }
    }

    fun rowOf(mark: Mark): ByteArray = (json.encodeToString(mark) + "\n").toByteArray()

    /** A new piece of the raw log. Flushing it makes everything so far readable, even if it never gets its ending. */
    fun newRaw(info: DriveInfo): RawFile {
        val file = FileOutputStream(File(path, "raw-${parts().size}.log.gz"))
        // the buffer comes before the compressor, which is slow to call for every few bytes
        val out = BufferedOutputStream(GZIPOutputStream(file, BUFFER, true), BUFFER)
        out.write(header(info))
        return RawFile(out, file)
    }

    fun header(info: DriveInfo) = "# start_epoch_ms=${info.startedAtMs} port=${if (info.demo) "demo" else "usb"}\n".toByteArray(Charsets.US_ASCII)

    /**
     * Hands over each stored message, oldest first, in a buffer that is reused: the message starts
     * at `from` and is `length` long. A log cut off by a crash ends where it was cut. Stops soon after
     * [wanted] says no.
     */
    fun eachMessage(wanted: () -> Boolean = { true }, snapshot: Snapshot? = null, each: (tMs: Long, row: ByteArray, from: Int, length: Int) -> Unit) {
        for (part in snapshot?.parts ?: parts()) eachRow(part, wanted, snapshot?.sizes?.get(part)) { row, length ->
            var t = 0L
            var i = 0
            while (i < length && row[i] in DIGITS) t = t * 10 + (row[i++] - '0'.code.toByte())
            if (i in 1..18 && i < length && row[i] == SPACE) each(t, row, i + 1, length - i - 1)
        }
    }

    /** When the raw log says the drive began, for a drive whose notes are lost. */
    fun startFromRaw(): Long? {
        var started: Long? = null
        parts().firstOrNull()?.let { part ->
            eachRow(part) { row, length ->
                if (started == null && row[0] == '#'.code.toByte()) started = String(row, 0, length, Charsets.US_ASCII).substringAfter("start_epoch_ms=").substringBefore(' ').toLongOrNull()
            }
        }
        return started
    }

    private fun parts(): List<File> = path.listFiles { f -> f.name.startsWith("raw-") }.orEmpty()
        .sortedBy { it.name.removePrefix("raw-").substringBefore('.').toIntOrNull() ?: 0 }

    /** The raw parts and their sizes at one moment: a drive still being recorded grows, and every pass of an export must read the same bytes. */
    class Snapshot(val parts: List<File>, val sizes: Map<File, Long>)

    fun snapshot(): Snapshot = parts().let { ps -> Snapshot(ps, ps.associateWith { it.length() }) }

    private fun eachRow(part: File, wanted: () -> Boolean = { true }, limit: Long? = null, each: (row: ByteArray, length: Int) -> Unit) {
        // Reads in plain chunks: a BufferedReader drops what it already holds when a cut-off file ends.
        val chunk = ByteArray(BUFFER)
        var row = ByteArray(256)
        var length = 0
        try {
            GZIPInputStream(part.inputStream().let { if (limit == null) it else Bounded(it, limit) }, BUFFER).use { input ->
                while (wanted()) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    for (i in 0 until n) {
                        val b = chunk[i]
                        // a row without its newline was cut short: it is never passed on
                        if (b == NEWLINE) { if (length > 0) each(row, length); length = 0; continue }
                        if (length == row.size) row = row.copyOf(length * 2)
                        row[length++] = b
                    }
                }
            }
        } catch (_: IOException) {
            // cut off by a crash; everything before this point has been passed on
        }
    }

    /** At most [left] bytes of [input]. */
    private class Bounded(input: java.io.InputStream, private var left: Long) : java.io.FilterInputStream(input) {
        override fun read(): Int = if (left <= 0) -1 else super.read().also { if (it >= 0) left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = super.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
    }

    class RawFile(private val out: OutputStream, private val file: FileOutputStream) {
        fun write(tMs: Long, line: ByteArray, length: Int) {
            out.write(tMs.toString().toByteArray(Charsets.US_ASCII))
            out.write(SPACE.toInt())
            out.write(line, 0, length)
            out.write(NEWLINE.toInt())
        }

        /** Survives the phone's power going, not only the app. */
        fun flush() { out.flush(); file.fd.sync() }
        fun close() = out.close()
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val DIGITS = '0'.code.toByte()..'9'.code.toByte()
        const val SPACE = ' '.code.toByte()
        const val NEWLINE = '\n'.code.toByte()
        const val BUFFER = 64 * 1024
    }
}
