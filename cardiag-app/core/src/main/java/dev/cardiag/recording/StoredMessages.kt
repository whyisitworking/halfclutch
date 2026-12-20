package dev.cardiag.recording

import dev.cardiag.board.BoardListener
import dev.cardiag.board.SlcanParser
import dev.cardiag.drive.DriveStore

/**
 * Reads a past drive's messages to [listener], telling [at] the time of each first. With [onlyIds]
 * the rest are passed over without being taken apart, which is much quicker. Stops soon after
 * [wanted] says no. Slow for a long drive.
 */
internal fun DriveStore.replay(id: String, listener: BoardListener, onlyIds: Set<Int>? = null, wanted: () -> Boolean = { true }, at: (tMs: Long) -> Unit) {
    val parser = SlcanParser(listener)
    val line = ByteArray(64)
    val names = onlyIds?.map { "%03X".format(it).toByteArray() }
    readRaw(id, wanted) { tMs, row, from, length ->
        if (length in 5 until line.size && (names == null || names.any { it[0] == row[from + 1] && it[1] == row[from + 2] && it[2] == row[from + 3] })) {
            at(tMs)
            System.arraycopy(row, from, line, 0, length)
            line[length] = '\r'.code.toByte()
            parser.feed(line, length + 1)
        }
    }
}
