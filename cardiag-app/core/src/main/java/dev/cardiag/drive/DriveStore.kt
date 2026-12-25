package dev.cardiag.drive

import dev.cardiag.share.writeDriveZip
import dev.cardiag.files.BUFFER
import dev.cardiag.files.Canlog
import dev.cardiag.files.newFolder
import dev.cardiag.files.writeAtomic
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.io.OutputStream

/** All drives on storage, one folder each. A crash loses at most what came after the last flush. */
class DriveStore(private val root: File, private val appVersion: String, private val freeBytes: () -> Long) {
    fun create(startedAtMs: Long, boardVersion: Int, demo: Boolean): DriveWriter {
        val id = newFolder(root, startedAtMs, "drive")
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
    fun list(): List<DriveInfo> = ids().mapNotNull { folder(it).notes.read() }.sortedByDescending { it.startedAtMs }

    fun marks(id: String): List<Mark> = folder(id).readMarks()

    /** Keeps the sound of what the driver said about the mark at [tMs]. It stays on the phone: [export] leaves it out. */
    fun saveWords(id: String, tMs: Long, sound: ByteArray) = writeAtomic(wordsFile(id, tMs), sound)

    /** The sound kept for the mark at [tMs], which may not exist. */
    fun wordsFile(id: String, tMs: Long) = folder(id).wordsFile(tMs)

    /** Marks a moment of a past drive, after those it has. Throws IOException if storage refuses. */
    fun mark(id: String, mark: Mark) = folder(id).run { RandomAccessFile(marksFile, "rw").use { file ->
        val end = file.length()
        // a row a crash cut short is closed first, so that it does not take this one with it
        val cut = end > 0 && file.run { seek(end - 1); read() } != '\n'.code
        file.seek(end)
        file.write(if (cut) byteArrayOf('\n'.code.toByte()) + rowOf(mark) else rowOf(mark))
    } }

    /** The phone's motion during the drive, oldest first. */
    internal fun motion(id: String): List<MotionRow> = folder(id).readMotion()

    /** Drives that a crash left open, or whose notes are damaged. Quick. */
    fun unfinished(): List<String> = ids().filter { folder(it).notes.read()?.ended != true }

    /**
     * Closes a drive a crash left open, from what its raw log really holds. Slow for a long drive.
     * If storage refuses, the drive stays as it is until the next time.
     */
    fun repair(id: String) = try {
        folder(id).notes.write(rebuild(id))
    } catch (_: IOException) {
        // tried again on the next start
    }

    /** Every stored message, as [DriveFolder.eachMessage] hands it over. */
    fun readRaw(id: String, wanted: () -> Boolean = { true }, each: (tMs: Long, row: ByteArray, from: Int, length: Int) -> Unit) =
        folder(id).eachMessage(wanted, each = each)

    /**
     * Writes a drive as one zip: raw.log with its pieces joined, the notes as they are, and [extra]
     * files. Only messages whose id is [wanted] go in. The raw log has every VIN in [vins], and any VIN
     * found in its own replies (up to 16 different ones), blanked (D46): the replies a drive asked for may hold the car's identity.
     * Two passes over the raw log, a third only when it holds a VIN not in [vins]; all stream, so memory is only that of
     * the replies open at once. Slow for a long drive.
     */
    fun export(id: String, wanted: (id: Int) -> Boolean, extra: Map<String, String>, to: OutputStream, vins: List<ByteArray> = emptyList()) {
        val folder = folder(id)
        // a drive still being recorded grows: every pass reads only what was there now (a part cut at its size is read as one cut by a crash)
        val snapshot = folder.snapshot()
        // the lines to share, as "<t> <row>\n"; read again for each pass
        val source = { sink: OutputStream ->
            val out = BufferedOutputStream(sink, BUFFER)
            val time = ByteArray(20)
            folder.eachMessage(snapshot = snapshot) { tMs, row, from, length ->
                if (Canlog.idAt(row, from, length).let { it >= 0 && wanted(it) }) Canlog.write(out, tMs, row, from, length, time)
            }
            out.flush()
        }
        writeDriveZip(to, folder.header(info(id)), source, vins, listOf(folder.notes.file, folder.marksFile, folder.motionFile), extra)
    }

    /** A file kept beside a drive that can always be worked out again. */
    internal fun cacheFile(id: String, name: String) = File(File(root, id), name)

    private fun ids() = root.listFiles { f -> f.isDirectory }.orEmpty().map { it.name }

    private fun folder(id: String) = DriveFolder(File(root, id))

    private fun info(id: String) = folder(id).notes.read() ?: rebuild(id)

    private fun rebuild(id: String): DriveInfo {
        val folder = folder(id)
        val known = folder.notes.read()
        var frames = 0L
        var length = 0L
        folder.eachMessage { tMs, _, _, _ -> frames++; length = maxOf(length, tMs) }
        folder.readMarks().forEach { length = maxOf(length, it.tMs) }
        // without messages to go by, the notes know best
        if (known?.rawStoppedAtMs != null) length = maxOf(length, known.lengthMs)
        val base = known ?: DriveInfo(id, id.substringBefore('-').toLongOrNull() ?: folder.startFromRaw() ?: folder.path.lastModified())
        return base.copy(frames = frames, lengthMs = length, ended = true)
    }
}
