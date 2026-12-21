package dev.cardiag.recording

import dev.cardiag.board.BoardListener
import dev.cardiag.board.SlcanParser
import dev.cardiag.car.CarCheck
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import java.io.OutputStream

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

/**
 * Whether a past drive was in the car of [profile]. The first seconds tell, which is quick; the
 * [whole] drive tells for certain, even if the adapter was moved to another car on the way.
 */
internal fun DriveStore.check(id: String, profile: CarProfile, whole: Boolean = false): CarCheck {
    val check = CarCheck(profile)
    var first = -1L
    var now = 0L
    val listener = object : BoardListener {
        override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) = check.hear(id, now)
        override fun onReply(text: String) = Unit
        override fun onRefused() = Unit
        override fun onDamaged() = Unit
    }
    replay(id, listener, wanted = { whole || now - first < CHECK_MS || check.known == null }) { now = it; if (first < 0) first = it }
    return check
}

/**
 * Writes a drive as one zip for someone else: what the car broadcast by itself and what was asked of it and
 * answered (D46), the notes, and, if it is the car of [profile], what its bytes mean. Every VIN in [vins], and
 * any in the drive's own replies, is blanked. Slow for a long drive.
 */
fun DriveStore.share(id: String, profile: CarProfile, to: OutputStream, vins: List<ByteArray> = emptyList()) =
    if (check(id, profile, whole = true).known == true) export(id, { it in profile.ids || CarCheck.isAsked(it) }, mapOf("signals.json" to profile.text), to, vins)
    else export(id, CarCheck::isShared, emptyMap(), to, vins)

private const val CHECK_MS = 10_000L
