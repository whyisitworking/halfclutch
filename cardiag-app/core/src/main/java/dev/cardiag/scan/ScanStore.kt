package dev.cardiag.scan

import dev.cardiag.asking.Answer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** All scans on storage, one folder each, plus a small file per car. Beside the drives' root, not inside it. */
class ScanStore(private val root: File) {
    fun create(info: ScanInfo): ScanWriter {
        var id = info.startedAtMs.toString()
        var n = 1
        root.mkdirs()
        while (!File(root, id).mkdirs()) {
            if (!File(root, id).exists()) throw IOException("cannot create a folder for the scan")
            id = "${info.startedAtMs}-${++n}"
        }
        try {
            return ScanWriter(folder(id), info.copy(id = id))
        } catch (e: IOException) {
            File(root, id).deleteRecursively()
            throw e
        }
    }

    /** Opens a scan again to add to it, as after the app was killed. */
    fun reopen(id: String): ScanWriter = ScanWriter(folder(id), checkNotNull(folder(id).readInfo()) { "no such scan: $id" })

    /** Newest first; only [car]'s when given. */
    fun list(car: String? = null): List<ScanInfo> =
        root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { ScanFolder(it).readInfo() }
            .filter { car == null || it.car == car }.sortedByDescending { it.startedAtMs }

    /** Every answer kept, in the order asked. A row a crash cut short is left out. */
    fun answers(id: String): List<Answer> = folder(id).readAnswers()

    /** True if some scan of [car] passed its first check. */
    fun firstCheckPassed(car: String): Boolean = list(car).any { it.firstCheck == "passed" }

    fun askingOff(car: String): Boolean = try {
        json.decodeFromString<CarFlags>(carFile(car).readText()).askingOff
    } catch (_: IOException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    fun setAskingOff(car: String, off: Boolean) {
        root.mkdirs()
        carFile(car).writeText(json.encodeToString(CarFlags(off)))
    }

    /** One zip: scan.json, results.csv and raw.log (its pieces joined). */
    fun export(id: String, to: OutputStream) {
        val folder = folder(id)
        ZipOutputStream(to).use { zip ->
            for (file in listOf(folder.infoFile, folder.resultsFile)) if (file.exists()) {
                zip.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zip) }
            }
            zip.putNextEntry(ZipEntry("raw.log"))
            folder.copyRaw(zip)
        }
    }

    private fun folder(id: String) = ScanFolder(File(root, id))
    private fun carFile(car: String) = File(root, "car-$car.json")

    private companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}

/**
 * Writes one scan. Not thread-safe: used by one clerk thread only, so it takes no locks. Answers go
 * to the file as they come, so that killing the app loses none; the raw log and a fsync wait for
 * the five-second flush, which is driven by the times given to [frame] and [answer]. May throw IOException.
 */
class ScanWriter internal constructor(private val folder: ScanFolder, private var info: ScanInfo) : Closeable {
    val id: String get() = info.id

    private val results = folder.openResults()
    private var raw: Pair<BufferedOutputStream, FileOutputStream>? = null
    private var nextFlush = 0L
    private var closed = false

    init {
        try { folder.writeInfo(info) } catch (e: Throwable) { results.close(); throw e }
    }

    /** [line] is the board's own text, without its CR. */
    fun frame(tMs: Long, line: ByteArray) {
        val (out) = raw ?: folder.newRaw(info).also { raw = it }
        out.write(tMs.toString().toByteArray(Charsets.US_ASCII))
        out.write(' '.code)
        out.write(line)
        out.write('\n'.code)
        tick(tMs)
    }

    fun answer(a: Answer) {
        results.write(ScanFolder.rowOf(a))
        tick(a.atMs)
    }

    fun info(update: (ScanInfo) -> ScanInfo) {
        info = update(info).copy(id = info.id)
        folder.writeInfo(info)
    }

    private fun tick(tMs: Long) {
        if (tMs < nextFlush) return
        nextFlush = tMs - tMs % FLUSH_MS + FLUSH_MS
        raw?.let { (out, file) -> out.flush(); file.fd.sync() }
        results.fd.sync()
    }

    override fun close() {
        if (closed) return
        closed = true
        try { raw?.first?.close() } finally { results.use { } }
    }

    private companion object {
        const val FLUSH_MS = 5_000L
    }
}
