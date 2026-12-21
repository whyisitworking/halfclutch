package dev.cardiag.drive

import dev.cardiag.coach.DriveCoach
import dev.cardiag.files.NEWLINE
import dev.cardiag.files.RawFile
import dev.cardiag.files.newRawPart
import dev.cardiag.files.rawHeader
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
 * [newRawPart]), marks.jsonl, motion.csv, words-<time of the mark>.wav for each time the driver spoke, and coach.json
 * once the coach has said how the drive went.
 */
internal class DriveFolder(val path: File) {
    val marksFile = File(path, "marks.jsonl")
    val motionFile = File(path, "motion.csv")
    val infoFile = File(path, "drive.json")
    val coachFile = File(path, "coach.json")
    fun wordsFile(tMs: Long) = File(path, "words-$tMs.wav")

    fun readInfo(): DriveInfo? = try {
        storedJson.decodeFromString<DriveInfo>(infoFile.readText())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null // damaged: it can be rebuilt from the raw log
    }

    fun writeInfo(info: DriveInfo) = writeAtomic(infoFile, storedJson.encodeToString(info).toByteArray())

    /** Null when there is none, or it is damaged. */
    fun readCoach(): DriveCoach? = try {
        if (coachFile.exists()) storedJson.decodeFromString<DriveCoach>(coachFile.readText()) else null
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null // a SerializationException is one
    }

    fun writeCoach(coach: DriveCoach) = writeAtomic(coachFile, storedJson.encodeToString(coach).toByteArray())

    fun readMarks(): List<Mark> {
        if (!marksFile.exists()) return emptyList()
        return marksFile.readLines().mapNotNull { row ->
            try { storedJson.decodeFromString<Mark>(row) } catch (_: SerializationException) { null } // half written in a crash
        }
    }

    fun rowOf(mark: Mark): ByteArray = (storedJson.encodeToString(mark) + "\n").toByteArray()

    fun newRaw(info: DriveInfo): RawFile = newRawPart(path, header(info))

    fun header(info: DriveInfo) = rawHeader(info.startedAtMs, if (info.demo) "demo" else "usb")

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

    private companion object {
        val DIGITS = '0'.code.toByte()..'9'.code.toByte()
        const val SPACE = ' '.code.toByte()
    }
}
