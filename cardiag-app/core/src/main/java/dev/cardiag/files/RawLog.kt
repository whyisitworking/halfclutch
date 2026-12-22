package dev.cardiag.files

import java.io.File

/**
 * The raw log being written in [folder], by a drive's writer or a scan's. A part is opened with the first message after
 * it is made or closed ([newRawPart], begun with [header]), so a pause leaves no empty part and the next one never
 * appends to the last. Not thread-safe: one thread owns it. Every function may throw IOException.
 */
internal class RawLog(private val folder: File, private val header: ByteArray) {
    private var part: RawFile? = null

    /** [line] is the board's own text, without its CR; its first [length] bytes are kept. */
    fun write(tMs: Long, line: ByteArray, length: Int) =
        (part ?: newRawPart(folder, header).also { part = it }).write(tMs, line, length)

    /** Survives the phone's power going ([RawFile.flush]); nothing when no part is open. */
    fun flush() { part?.flush() }

    /** Ends the open part, synced whole ([RawFile.close]). The next message begins a new part. */
    fun close() {
        val open = part
        part = null
        open?.close()
    }
}
