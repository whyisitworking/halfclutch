package dev.cardiag.drive

import dev.cardiag.asking.VinMask
import dev.cardiag.coach.DriveCoach
import dev.cardiag.files.BUFFER
import dev.cardiag.files.newFolder
import dev.cardiag.files.writeAtomic
import dev.cardiag.files.writeDecimal
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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
    fun list(): List<DriveInfo> = ids().mapNotNull { folder(it).readInfo() }.sortedByDescending { it.startedAtMs }

    fun marks(id: String): List<Mark> = folder(id).readMarks()

    /** Keeps the sound of what the driver said about the mark at [tMs]. It stays on the phone: [export] leaves it out. */
    fun saveWords(id: String, tMs: Long, sound: ByteArray) = writeAtomic(wordsFile(id, tMs), sound)

    /** The sound kept for the mark at [tMs], which may not exist. */
    fun wordsFile(id: String, tMs: Long) = folder(id).wordsFile(tMs)

    /** Keeps what the coach said about the drive, off the board's thread. A write that fails keeps nothing: the drive simply has none. */
    fun saveCoach(id: String, coach: DriveCoach) = try {
        folder(id).writeCoach(coach)
    } catch (_: IOException) {
        // storage full, or the drive's folder gone
    }

    /** What the coach said about the drive; null when it said nothing, or the file is damaged. */
    fun coach(id: String): DriveCoach? = folder(id).readCoach()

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
        folder(id).eachMessage(wanted, each = each)

    /**
     * Writes a drive as one zip: raw.log with its pieces joined, the notes (coach.json too) as they are, and [extra]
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
                if (idAt(row, from, length).let { it >= 0 && wanted(it) }) {
                    out.writeDecimal(tMs, time)
                    out.write(' '.code)
                    out.write(row, from, length)
                    out.write('\n'.code)
                }
            }
            out.flush()
        }
        // read once before anything is written, so that no line goes out unmasked
        val log = VinMask.prepareRawLog(source, vins.distinctBy { it.toList() })
        ZipOutputStream(to).use { zip ->
            // every entry is written through one buffer, flushed before the next entry starts
            val out = BufferedOutputStream(zip, BUFFER)
            fun entry(name: String, write: (OutputStream) -> Unit) {
                out.flush()
                zip.putNextEntry(ZipEntry(name))
                write(out)
                out.flush()
            }
            entry("raw.log") {
                it.write(folder.header(info(id)))
                it.write(HEADER.toByteArray())
                if (log.vins.isNotEmpty()) it.write(BLANKED.toByteArray())
                log.writeTo(it)
            }
            for (file in listOf(folder.infoFile, folder.marksFile, folder.motionFile, folder.coachFile)) if (file.exists()) {
                entry(file.name) { out -> file.inputStream().use { it.copyTo(out) } }
            }
            for ((name, text) in extra) entry(name) { it.write(text.toByteArray()) }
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

    /** The id of a message, 3 hex digits after a t or 8 after a T; or -1. */
    private fun idAt(row: ByteArray, from: Int, length: Int): Int {
        val digits = when (row[from].toInt()) { 't'.code -> 3; 'T'.code -> 8; else -> return -1 }
        if (length < digits + 2) return -1
        var id = 0
        for (i in from + 1..from + digits) id = (id shl 4) or Character.digit(row[i].toInt(), 16).also { if (it < 0) return -1 }
        return id
    }

    private companion object {
        const val HEADER = "# what the car broadcasts by itself, and what was asked of it and answered\n"
        const val BLANKED = "# the car's identity number is blanked\n"
    }
}
