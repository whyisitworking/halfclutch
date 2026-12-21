package dev.cardiag.files

import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

// What a drive's folder and a scan's folder keep alike: notes in JSON, files written whole, and a raw log in pieces
// (raw-0.log.gz, then raw-1 and so on, so a cut-off piece is never appended to) in the format of tools/canlog.py.

/** The notes' JSON: a field this version does not know is skipped, and every default is written. */
internal val storedJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** How often what is being written is flushed and synced to storage. */
internal const val FLUSH_MS = 5_000L

/** The size of every buffer that reads or writes a stored file. */
internal const val BUFFER = 64 * 1024
internal const val NEWLINE = '\n'.code.toByte()

/** Writes [value] (not negative) in decimal digits, without making a string; [scratch] holds at least 20 bytes. */
internal fun OutputStream.writeDecimal(value: Long, scratch: ByteArray) {
    var at = scratch.size
    var t = value
    do { scratch[--at] = ('0'.code + (t % 10).toInt()).toByte(); t /= 10 } while (t > 0)
    write(scratch, at, scratch.size - at)
}

/** Makes a new folder in [root] named for [startedAtMs], then "-2", "-3" and so on after it while one is there; returns its name. */
internal fun newFolder(root: File, startedAtMs: Long, what: String): String {
    var id = startedAtMs.toString()
    var n = 1
    while (!File(root, id).mkdirs()) {
        if (!File(root, id).exists()) throw IOException("cannot create a folder for the $what")
        id = "$startedAtMs-${++n}"
    }
    return id
}

/** Writes a whole file in a single step, so a crash leaves either the old or the new, never half of one. */
internal fun writeAtomic(file: File, bytes: ByteArray) {
    val fresh = File(file.parentFile, "${file.name}.new")
    FileOutputStream(fresh).use { it.write(bytes); it.fd.sync() }
    Files.move(fresh.toPath(), file.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
}

/** The raw log's pieces in [folder], in order. */
internal fun rawParts(folder: File): List<File> = folder.listFiles { f -> f.name.startsWith("raw-") }.orEmpty()
    .sortedBy { it.name.removePrefix("raw-").substringBefore('.').toIntOrNull() ?: 0 }

internal fun rawHeader(startedAtMs: Long, port: String) = "# start_epoch_ms=$startedAtMs port=$port\n".toByteArray(Charsets.US_ASCII)

/** A new piece of the raw log in [folder], begun with [header]. Flushing it makes everything so far readable, even if it never gets its ending. */
internal fun newRawPart(folder: File, header: ByteArray): RawFile {
    val file = FileOutputStream(File(folder, "raw-${rawParts(folder).size}.log.gz"))
    // the buffer comes before the compressor, which is slow to call for every few bytes
    val out = BufferedOutputStream(GZIPOutputStream(file, BUFFER, true), BUFFER)
    out.write(header)
    return RawFile(out, file)
}

/**
 * Hands over a raw piece unpacked, a chunk at a time in a buffer that is reused, while [wanted]; only its first [limit]
 * bytes on storage when given. A piece a crash cut off ends where it was cut.
 */
internal fun readRawPart(part: File, limit: Long? = null, wanted: () -> Boolean = { true }, each: (chunk: ByteArray, n: Int) -> Unit) {
    // only reading is guarded: a crash cuts a part short, and everything before the cut has been passed on. What [each]
    // does with a chunk (writing it to a share, say) may fail by itself, and that is not a cut part.
    val input = try {
        GZIPInputStream(part.inputStream().let { if (limit == null) it else Bounded(it, limit) }, BUFFER)
    } catch (_: IOException) {
        return
    }
    val chunk = ByteArray(BUFFER)
    input.use {
        while (wanted()) {
            val n = try { input.read(chunk) } catch (_: IOException) { -1 }
            if (n < 0) break
            each(chunk, n)
        }
    }
}

/** One piece of the raw log being written: a line "<t> <text>" for each message. */
internal class RawFile(private val out: OutputStream, private val file: FileOutputStream) {
    private val time = ByteArray(20)

    fun write(tMs: Long, line: ByteArray, length: Int) {
        out.writeDecimal(tMs, time)
        out.write(' '.code)
        out.write(line, 0, length)
        out.write(NEWLINE.toInt())
    }

    /** Survives the phone's power going, not only the app. */
    fun flush() { out.flush(); file.fd.sync() }
    fun close() = out.close()
}

/** At most [left] bytes of [input]. */
private class Bounded(input: InputStream, private var left: Long) : FilterInputStream(input) {
    override fun read(): Int = if (left <= 0) -1 else super.read().also { if (it >= 0) left-- }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (left <= 0) return -1
        val n = super.read(b, off, minOf(len.toLong(), left).toInt())
        if (n > 0) left -= n
        return n
    }
}
