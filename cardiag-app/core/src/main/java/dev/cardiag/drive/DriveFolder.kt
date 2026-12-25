package dev.cardiag.drive

import dev.cardiag.files.Canlog
import dev.cardiag.files.NEWLINE
import dev.cardiag.files.InfoFile
import dev.cardiag.files.RawLog
import dev.cardiag.files.newRawPart
import dev.cardiag.files.rawParts
import dev.cardiag.files.readRawPart
import dev.cardiag.files.storedJson
import dev.cardiag.files.writeAtomic
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.IOException

/**
 * The files of one drive: drive.json, raw-0.log.gz (then raw-1 and so on after each pause; see
 * [newRawPart]), marks.jsonl, motion.csv and words-<time of the mark>.wav for each time the driver spoke.
 */
internal class DriveFolder(val path: File) {
    val marksFile = File(path, "marks.jsonl")
    val motionFile = File(path, "motion.csv")
    /** drive.json. */
    val notes = InfoFile(File(path, "drive.json"), DriveInfo.serializer())
    fun wordsFile(tMs: Long) = File(path, "words-$tMs.wav")

    fun readMarks(): List<Mark> {
        if (!marksFile.exists()) return emptyList()
        return marksFile.readLines().mapNotNull { row ->
            try { storedJson.decodeFromString<Mark>(row) } catch (_: SerializationException) { null } // half written in a crash
        }
    }

    /** The phone's motion, oldest first; a row that lacks a reading, or was cut short, is left out. */
    fun readMotion(): List<MotionRow> {
        if (!motionFile.exists()) return emptyList()
        return motionFile.useLines { rows ->
            rows.drop(1).mapNotNull { row ->
                val parts = row.split(',')
                val tMs = parts[0].toLongOrNull()
                val v = parts.drop(1).take(6).mapNotNull(String::toFloatOrNull)
                if (tMs == null || v.size < 6) null else MotionRow(tMs, v.toFloatArray())
            }.toList()
        }
    }

    fun rowOf(mark: Mark): ByteArray = (storedJson.encodeToString(mark) + "\n").toByteArray()

    fun rawLog(info: DriveInfo) = RawLog(path, header(info))

    fun header(info: DriveInfo) = Canlog.header(info.startedAtMs, if (info.demo) "demo" else "usb")

    /**
     * Hands over each stored message, oldest first, in a buffer that is reused: the message starts
     * at `from` and is `length` long. A log cut off by a crash ends where it was cut. Stops soon after
     * [wanted] says no.
     */
    fun eachMessage(wanted: () -> Boolean = { true }, snapshot: Snapshot? = null, each: (tMs: Long, row: ByteArray, from: Int, length: Int) -> Unit) {
        for (part in snapshot?.parts ?: parts()) eachRow(part, wanted, snapshot?.sizes?.get(part)) { row, length ->
            val at = Canlog.textAt(row, length)
            if (at >= 0) each(Canlog.timeOf(row, at), row, at, length - at)
        }
    }

    /** When the raw log says the drive began, for a drive whose notes are lost. */
    fun startFromRaw(): Long? {
        var started: Long? = null
        parts().firstOrNull()?.let { part ->
            eachRow(part) { row, length ->
                if (started == null) started = Canlog.startOf(row, length)
            }
        }
        return started
    }

    private fun parts(): List<File> = rawParts(path)

    /** The raw parts and their sizes at one moment: a drive still being recorded grows, and every pass of an export must read the same bytes. */
    class Snapshot(val parts: List<File>, val sizes: Map<File, Long>)

    fun snapshot(): Snapshot = parts().let { ps -> Snapshot(ps, ps.associateWith { it.length() }) }

    private fun eachRow(part: File, wanted: () -> Boolean = { true }, limit: Long? = null, each: (row: ByteArray, length: Int) -> Unit) {
        // Reads in plain chunks: a BufferedReader drops what it already holds when a cut-off file ends.
        var row = ByteArray(256)
        var length = 0
        readRawPart(part, limit, wanted) { chunk, n ->
            for (i in 0 until n) {
                val b = chunk[i]
                // a row without its newline was cut short: it is never passed on
                if (b == NEWLINE) { if (length > 0) each(row, length); length = 0; continue }
                if (length == row.size) row = row.copyOf(length * 2)
                row[length++] = b
            }
        }
    }
}

/** The phone's acceleration (m/s², with gravity) and spin (rad/s), each along its three sides, at [tMs] of a drive. */
internal class MotionRow(val tMs: Long, val v: FloatArray)
