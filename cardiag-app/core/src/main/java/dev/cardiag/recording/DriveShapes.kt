package dev.cardiag.recording

import dev.cardiag.board.BoardListener
import dev.cardiag.board.SlcanParser
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.live.effort
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** A whole drive as one line: engine speed, and how hard the engine worked, at evenly spaced moments. */
class DriveShape(val rpm: FloatArray, val effort: FloatArray)

/** Works out the line of each past drive, once, and keeps it beside the drive. Slow: not for the main thread. */
class DriveShapes(private val store: DriveStore, profile: CarProfile) {
    private val speed = profile.decoders.firstOrNull { it.key == "engine_speed" }
    private val torque = profile.decoders.firstOrNull { it.key == "engine_torque" }

    fun of(drive: DriveInfo): DriveShape = kept(drive.id) ?: workOut(drive).also { if (drive.ended) keep(drive.id, it) }

    /** Each point is the value at its moment; one that was not heard repeats the one before. */
    private fun workOut(drive: DriveInfo): DriveShape {
        val shape = DriveShape(FloatArray(POINTS), FloatArray(POINTS))
        var tMs = 0L
        var filled = 0
        var rpm = 0f
        var effort = 0f
        val parser = SlcanParser(object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                val i = (tMs * POINTS / (drive.lengthMs + 1)).toInt().coerceIn(0, POINTS - 1)
                while (filled < i) { filled++; if (filled > 0) { shape.rpm[filled] = rpm; shape.effort[filled] = effort } }
                if (id == speed?.id) speed.read(data, length)?.let { rpm = it; shape.rpm[i] = it }
                if (id == torque?.id) torque.read(data, length)?.let { effort = effort(it, rpm); shape.effort[i] = effort }
            }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
        })
        val buffer = ByteArray(64)
        val wanted = setOfNotNull(speed?.id, torque?.id).map { "%03X".format(it).toByteArray() }
        store.readRawBytes(drive.id) { t, row, from, length ->
            if (length in 5 until buffer.size && wanted.any { it[0] == row[from + 1] && it[1] == row[from + 2] && it[2] == row[from + 3] }) {
                tMs = t
                System.arraycopy(row, from, buffer, 0, length)
                buffer[length] = '\r'.code.toByte()
                parser.feed(buffer, length + 1)
            }
        }
        return shape
    }

    private fun kept(id: String): DriveShape? = try {
        DataInputStream(store.notesFile(id, FILE).inputStream().buffered()).use { file ->
            if (file.readInt() != VERSION) null
            else DriveShape(FloatArray(POINTS) { file.readFloat() }, FloatArray(POINTS) { file.readFloat() })
        }
    } catch (_: IOException) {
        null // not worked out yet, or cut short: it is worked out again
    }

    private fun keep(id: String, shape: DriveShape) = try {
        DataOutputStream(store.notesFile(id, FILE).outputStream().buffered()).use { file ->
            file.writeInt(VERSION)
            shape.rpm.forEach(file::writeFloat)
            shape.effort.forEach(file::writeFloat)
        }
    } catch (_: IOException) {
        // only a shortcut for next time
    }

    companion object {
        const val POINTS = 230
        private const val FILE = "shape.bin"

        /** Raise it when the lines are worked out differently, so that old ones are made again. */
        private const val VERSION = 2
    }
}
