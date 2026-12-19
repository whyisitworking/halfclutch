package dev.cardiag.drive

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** What is known about one drive. All times but [startedAtMs] count from its start, on a clock that never jumps. */
@Serializable
data class DriveInfo(
    val id: String,
    val startedAtMs: Long,
    val lengthMs: Long = 0,
    val ended: Boolean = false,
    val demo: Boolean = false,
    val frames: Long = 0,
    val gaps: List<Gap> = emptyList(),
    val droppedByBoard: Boolean = false,
    /** When the raw log stopped because the phone was nearly full. */
    val rawStoppedAtMs: Long? = null,
    val boardVersion: Int = 0,
    val appVersion: String = "",
)

/** A stretch that was not recorded: "cable", "stopped", "app", "full" or "lost". */
@Serializable
data class Gap(val fromMs: Long, val toMs: Long, val why: String)

/** A marked moment. [by] is "you" or "app". */
@Serializable
data class Mark(val tMs: Long, val by: String, val kind: String, val text: String? = null)

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/**
 * One folder per drive: drive.json, raw-0.log.gz (then raw-1 and so on after each reopening),
 * marks.jsonl and motion.csv. The raw log has the format of tools/canlog.py. A crash loses at most
 * what came after the last flush.
 */
class DriveStore(private val root: File, private val appVersion: String, private val freeBytes: () -> Long) {
    fun create(startedAtMs: Long, boardVersion: Int, demo: Boolean): DriveWriter {
        var id = startedAtMs.toString()
        var n = 1
        while (!File(root, id).mkdirs()) {
            if (!File(root, id).exists()) throw IOException("cannot create a folder for the drive")
            id = "$startedAtMs-${++n}"
        }
        return DriveWriter(File(root, id), DriveInfo(id, startedAtMs, demo = demo, boardVersion = boardVersion, appVersion = appVersion), freeBytes)
    }

    fun reopen(id: String): DriveWriter {
        val info = read(id) ?: rebuild(id)
        return DriveWriter(File(root, id), info.copy(ended = false), freeBytes)
    }

    /** Newest first. */
    fun list(): List<DriveInfo> = ids().mapNotNull { read(it) }.sortedByDescending { it.startedAtMs }

    fun marks(id: String): List<Mark> {
        val file = File(File(root, id), MARKS)
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { row ->
            try { json.decodeFromString<Mark>(row) } catch (_: SerializationException) { null }
        }
    }

    /** Drives that a crash left open, or whose notes are damaged. Quick. */
    fun unfinished(): List<String> = ids().filter { read(it)?.ended != true }

    /**
     * Closes a drive a crash left open, from what its raw log really holds. Slow for a long drive.
     * Returns false if storage refused; the drive then stays as it is until the next time.
     */
    fun repair(id: String): Boolean = try {
        save(File(root, id), rebuild(id))
        true
    } catch (_: IOException) {
        false
    }

    fun recover() = unfinished().forEach { repair(it) }

    /** Reads every stored line of a drive, oldest first. A log cut off by a crash ends where it was cut. */
    fun readRaw(id: String, each: (tMs: Long, line: String) -> Unit) {
        for (part in parts(File(root, id))) forEachRow(part) { bytes, length ->
            val t = timeOf(bytes, length)
            if (t >= 0) each(t, String(bytes, 0, length, Charsets.US_ASCII).substringAfter(' '))
        }
    }

    /** Like [readRaw], but hands over the bytes, which is far quicker for a long drive. The buffer is reused. */
    fun readRawBytes(id: String, each: (tMs: Long, row: ByteArray, from: Int, length: Int) -> Unit) {
        for (part in parts(File(root, id))) forEachRow(part) { bytes, length ->
            val t = timeOf(bytes, length)
            if (t < 0) return@forEachRow
            var from = 0
            while (bytes[from] != ' '.code.toByte()) from++
            each(t, bytes, from + 1, length - from - 1)
        }
    }

    /**
     * Writes a whole drive as one zip: raw.log, with its pieces joined and any unfinished ending left
     * out, the notes as they are, and [extra] files. Slow for a long drive.
     */
    fun export(id: String, extra: Map<String, String>, to: OutputStream) {
        val folder = File(root, id)
        ZipOutputStream(to.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("raw.log"))
            val info = read(id) ?: rebuild(id)
            zip.write(header(info).toByteArray(Charsets.US_ASCII))
            for (part in parts(folder)) forEachRow(part) { row, length ->
                if (timeOf(row, length) >= 0) { zip.write(row, 0, length); zip.write('\n'.code) }
            }
            for (name in listOf(INFO, MARKS, MOTION)) File(folder, name).takeIf { it.exists() }?.let { file ->
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
            }
            for ((name, text) in extra) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) }
        }
    }

    /** A file kept beside a drive that can always be worked out again. */
    fun notesFile(id: String, name: String) = File(File(root, id), name)

    private fun ids() = root.listFiles { f -> f.isDirectory }.orEmpty().map { it.name }

    private fun read(id: String): DriveInfo? = try {
        json.decodeFromString<DriveInfo>(File(File(root, id), INFO).readText())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun rebuild(id: String): DriveInfo {
        val known = read(id)
        var frames = 0L
        var length = 0L
        for (part in parts(File(root, id))) forEachRow(part) { bytes, n ->
            val t = timeOf(bytes, n)
            if (t >= 0) { frames++; length = maxOf(length, t) }
        }
        marks(id).forEach { length = maxOf(length, it.tMs) }
        var started = known?.startedAtMs ?: id.substringBefore('-').toLongOrNull()
        if (started == null) parts(File(root, id)).firstOrNull()?.let { part ->
            forEachRow(part) { bytes, n -> if (started == null && bytes[0] == '#'.code.toByte()) started = String(bytes, 0, n, Charsets.US_ASCII).substringAfter("start_epoch_ms=").substringBefore(' ').toLongOrNull() }
        }
        val base = known ?: DriveInfo(id, started ?: File(root, id).lastModified())
        return base.copy(frames = frames, lengthMs = maxOf(length, if (known?.rawStoppedAtMs != null) known.lengthMs else 0), ended = true)
    }

    /** The time at the start of a row, or -1 for a comment or anything else. */
    private fun timeOf(row: ByteArray, length: Int): Long {
        var t = 0L
        var i = 0
        while (i < length && row[i] in DIGITS) t = t * 10 + (row[i++] - '0'.code.toByte())
        return if (i in 1..18 && i < length && row[i] == ' '.code.toByte()) t else -1
    }

    /** Hands over each whole row in a buffer that is reused. */
    private fun forEachRow(part: File, each: (bytes: ByteArray, length: Int) -> Unit) {
        // Reads in plain chunks: a BufferedReader drops what it already holds when a cut-off file ends.
        val chunk = ByteArray(32 * 1024)
        var row = ByteArray(256)
        var length = 0
        try {
            GZIPInputStream(part.inputStream(), chunk.size).use { input ->
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    for (i in 0 until n) {
                        val b = chunk[i]
                        // a row without its newline was cut short: it is never passed on
                        if (b == '\n'.code.toByte()) { if (length > 0) each(row, length); length = 0; continue }
                        if (length == row.size) row = row.copyOf(length * 2)
                        row[length++] = b
                    }
                }
            }
        } catch (_: IOException) {
            // cut off by a crash; everything before this point has been passed on
        }
    }
}

private val DIGITS = '0'.code.toByte()..'9'.code.toByte()
private const val INFO = "drive.json"
private const val MARKS = "marks.jsonl"
private const val MOTION = "motion.csv"
private const val FLUSH_MS = 5_000L
private const val NEARLY_FULL_BYTES = 500_000_000L

private fun header(info: DriveInfo) = "# start_epoch_ms=${info.startedAtMs} port=${if (info.demo) "demo" else "usb"}\n"

private fun parts(folder: File): List<File> = folder.listFiles { f -> f.name.startsWith("raw-") }.orEmpty()
    .sortedBy { it.name.removePrefix("raw-").substringBefore('.').toIntOrNull() ?: 0 }

private fun save(folder: File, info: DriveInfo) {
    val fresh = File(folder, "$INFO.new")
    FileOutputStream(fresh).use { it.write(json.encodeToString(info).toByteArray()); it.fd.sync() }
    Files.move(fresh.toPath(), File(folder, INFO).toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
}

/** Writes one drive. Not thread-safe: one thread owns it. */
class DriveWriter internal constructor(private val folder: File, private var info: DriveInfo, private val freeBytes: () -> Long) : Closeable {
    val id: String get() = info.id
    val startedAtMs: Long get() = info.startedAtMs

    /** True while the phone is too full to keep every message. */
    var storageLow = false
        private set

    private var frames = info.frames
    private var lengthMs = info.lengthMs
    private var raw: OutputStream? = null
    private var rawFile: FileOutputStream? = null
    private val marks = FileOutputStream(File(folder, MARKS), true)
    private val motionFile = FileOutputStream(File(folder, MOTION), true)
    private val motion = BufferedOutputStream(motionFile)
    private var nextFlush = info.lengthMs - info.lengthMs % FLUSH_MS + FLUSH_MS
    private var fullSince = -1L
    private var closed = false

    init {
        if (File(folder, MOTION).length() == 0L) motion.write("t_ms,ax,ay,az,gx,gy,gz,hpa\n".toByteArray())
        checkSpace(info.lengthMs)
        save(folder, info)
    }

    /** [line] is the board's own text, without its CR. */
    fun frame(tMs: Long, line: ByteArray, length: Int) {
        val out = raw ?: if (storageLow) return else openRaw()
        out.write(tMs.toString().toByteArray(Charsets.US_ASCII))
        out.write(' '.code)
        out.write(line, 0, length)
        out.write('\n'.code)
        frames++
        if (tMs > lengthMs) lengthMs = tMs
    }

    fun mark(mark: Mark) {
        marks.write((json.encodeToString(mark) + "\n").toByteArray())
        marks.fd.sync()
        reached(mark.tMs)
    }

    fun gap(gap: Gap) {
        info = info.copy(gaps = info.gaps + gap)
        reached(gap.toMs)
    }

    fun motion(row: String) = motion.write((row + "\n").toByteArray(Charsets.US_ASCII))

    fun boardDroppedFrames() {
        info = info.copy(droppedByBoard = true)
    }

    /** Call often. Writes everything to storage each time five seconds have passed. */
    fun tick(tMs: Long) {
        if (tMs < nextFlush) return
        nextFlush = tMs - tMs % FLUSH_MS + FLUSH_MS
        if (storageLow) reached(tMs) // no messages say how far the drive has come
        raw?.flush()
        motion.flush()
        // survives the phone's power going, not only the app
        rawFile?.fd?.sync()
        motionFile.fd.sync()
        checkSpace(tMs)
        saveInfo()
    }

    private fun saveInfo() {
        info = info.copy(frames = frames, lengthMs = lengthMs)
        save(folder, info)
    }

    private fun reached(tMs: Long) {
        if (tMs > lengthMs) lengthMs = tMs
    }

    private fun checkSpace(tMs: Long) {
        val low = freeBytes() < NEARLY_FULL_BYTES
        if (low == storageLow) return
        storageLow = low
        if (low) {
            closeRaw()
            fullSince = tMs
            info = info.copy(rawStoppedAtMs = info.rawStoppedAtMs ?: tMs)
        } else {
            gap(Gap(fullSince, tMs, "full"))
        }
    }

    private fun openRaw(): OutputStream {
        val file = File(folder, "raw-${parts(folder).size}.log.gz")
        // syncFlush makes each flush readable even if the file never gets its ending
        val bytes = FileOutputStream(file).also { rawFile = it }
        val out = GZIPOutputStream(BufferedOutputStream(bytes, 64 * 1024), 64 * 1024, true)
        out.write(header(info).toByteArray(Charsets.US_ASCII))
        raw = out
        return out
    }

    private fun closeRaw() {
        val open = raw
        raw = null
        rawFile = null
        open?.close()
    }

    /** Closes every file even if one of them refuses. */
    override fun close() {
        if (closed) return
        closed = true
        marks.use { motion.use { closeRaw() } }
        info = info.copy(ended = true)
        saveInfo()
    }
}
