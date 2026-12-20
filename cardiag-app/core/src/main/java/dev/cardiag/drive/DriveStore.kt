package dev.cardiag.drive

import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** All drives on storage, one folder each. A crash loses at most what came after the last flush. */
class DriveStore(private val root: File, private val appVersion: String, private val freeBytes: () -> Long) {
    fun create(startedAtMs: Long, boardVersion: Int, demo: Boolean): DriveWriter {
        var id = startedAtMs.toString()
        var n = 1
        while (!File(root, id).mkdirs()) {
            if (!File(root, id).exists()) throw IOException("cannot create a folder for the drive")
            id = "$startedAtMs-${++n}"
        }
        val info = DriveInfo(id, startedAtMs, demo = demo, boardVersion = boardVersion, appVersion = appVersion)
        try {
            return DriveWriter(folder(id), info, freeBytes)
        } catch (e: IOException) {
            File(root, id).deleteRecursively() // or it would come back as a drive of no length
            throw e
        }
    }

    fun reopen(id: String): DriveWriter = DriveWriter(folder(id), info(id).copy(ended = false), freeBytes)

    /** Newest first. */
    fun list(): List<DriveInfo> = ids().mapNotNull { folder(it).readInfo() }.sortedByDescending { it.startedAtMs }

    fun marks(id: String): List<Mark> = folder(id).readMarks()

    /** Keeps the sound of what the driver said about the mark at [tMs]. It stays on the phone: [export] leaves it out. */
    fun saveWords(id: String, tMs: Long, sound: ByteArray) = folder(id).write(wordsFile(id, tMs), sound)

    /** The sound kept for the mark at [tMs], which may not exist. */
    fun wordsFile(id: String, tMs: Long) = folder(id).wordsFile(tMs)

    /** Drives that a crash left open, or whose notes are damaged. Quick. */
    fun unfinished(): List<String> = ids().filter { folder(it).readInfo()?.ended != true }

    /**
     * Closes a drive a crash left open, from what its raw log really holds. Slow for a long drive.
     * If storage refuses, the drive stays as it is until the next time.
     */
    fun repair(id: String) = try {
        folder(id).writeInfo(rebuild(id))
    } catch (_: IOException) {
        // tried again on the next start
    }

    /** Every stored message, as [DriveFolder.eachMessage] hands it over. */
    fun readRaw(id: String, wanted: () -> Boolean = { true }, each: (tMs: Long, row: ByteArray, from: Int, length: Int) -> Unit) =
        folder(id).eachMessage(wanted, each)

    /**
     * Writes a drive as one zip: raw.log with its pieces joined, the notes as they are, and [extra]
     * files. Only messages with an id in [onlyIds] go in: what the car broadcasts by itself. Answers
     * to another tester, which could hold the car's identity, stay on the phone. Slow for a long drive.
     */
    fun export(id: String, onlyIds: Set<Int>, extra: Map<String, String>, to: OutputStream) {
        val folder = folder(id)
        ZipOutputStream(to).use { zip ->
            zip.putNextEntry(ZipEntry("raw.log"))
            val out = BufferedOutputStream(zip, 64 * 1024)
            out.write(folder.header(info(id)))
            out.write("# only messages the car broadcasts by itself\n".toByteArray())
            folder.eachMessage { tMs, row, from, length ->
                if (length > 4 && row[from] == 't'.code.toByte() && idAt(row, from + 1) in onlyIds) {
                    out.write(tMs.toString().toByteArray(Charsets.US_ASCII))
                    out.write(' '.code)
                    out.write(row, from, length)
                    out.write('\n'.code)
                }
            }
            out.flush()
            for (file in listOf(folder.infoFile, folder.marksFile, folder.motionFile)) if (file.exists()) {
                zip.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zip) }
            }
            for ((name, text) in extra) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) }
        }
    }

    /** A file kept beside a drive that can always be worked out again. */
    internal fun cacheFile(id: String, name: String) = File(File(root, id), name)

    private fun ids() = root.listFiles { f -> f.isDirectory }.orEmpty().map { it.name }

    private fun folder(id: String) = DriveFolder(File(root, id))

    private fun info(id: String) = folder(id).readInfo() ?: rebuild(id)

    private fun rebuild(id: String): DriveInfo {
        val folder = folder(id)
        val known = folder.readInfo()
        var frames = 0L
        var length = 0L
        folder.eachMessage { tMs, _, _, _ -> frames++; length = maxOf(length, tMs) }
        folder.readMarks().forEach { length = maxOf(length, it.tMs) }
        // without messages to go by, the notes know best
        if (known?.rawStoppedAtMs != null) length = maxOf(length, known.lengthMs)
        val base = known ?: DriveInfo(id, id.substringBefore('-').toLongOrNull() ?: folder.startFromRaw() ?: folder.path.lastModified())
        return base.copy(frames = frames, lengthMs = length, ended = true)
    }

    /** The three hex digits of an id, or -1. */
    private fun idAt(row: ByteArray, at: Int): Int {
        var id = 0
        for (i in at until at + 3) id = (id shl 4) or Character.digit(row[i].toInt(), 16).also { if (it < 0) return -1 }
        return id
    }
}
