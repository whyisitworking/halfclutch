package dev.cardiag.drive

import dev.cardiag.files.FLUSH_MS
import dev.cardiag.files.RawFile
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.FileOutputStream

/** Writes one drive. Not thread-safe: one thread owns it. Every function may throw IOException. */
class DriveWriter internal constructor(private val folder: DriveFolder, private var info: DriveInfo, private val freeBytes: () -> Long) : Closeable {
    val id: String get() = info.id

    /** True while the phone is too full to keep messages. */
    var storageLow = false
        private set

    // counted apart from [info], which would otherwise be copied for every message
    private var frames = info.frames
    private var damaged = info.damagedLines
    private var lengthMs = info.lengthMs

    private var raw: RawFile? = null
    private val marks = FileOutputStream(folder.marksFile, true)
    private val motionFile = FileOutputStream(folder.motionFile, true)
    private val motion = BufferedOutputStream(motionFile)
    private var nextFlush = lengthMs - lengthMs % FLUSH_MS + FLUSH_MS
    private var fullSince = 0L
    private var closed = false

    init {
        try {
            if (folder.motionFile.length() == 0L) motion.write("t_ms,ax,ay,az,gx,gy,gz,hpa\n".toByteArray())
            checkSpace(lengthMs)
            saveInfo()
        } catch (e: Throwable) {
            marks.use { motion.close() }
            throw e
        }
    }

    /** [line] is the board's own text, without its CR. */
    fun frame(tMs: Long, line: ByteArray, length: Int) {
        if (storageLow) return
        val out = raw ?: folder.newRaw(info).also { raw = it }
        out.write(tMs, line, length)
        frames++
        reached(tMs)
    }

    /** A line arrived broken and could not be kept. */
    fun damaged() { damaged++ }

    fun boardDroppedFrames() { info = info.copy(droppedByBoard = true) }

    /** A fault in the app ends the drive: said in its notes, saved on [close]. */
    fun endedByFault() { info = info.copy(endedBy = "app fault") }

    /** The newest asking summary; saved with the rest of the notes. */
    fun asking(summary: AskingSummary) { info = info.copy(asking = summary) }

    fun mark(mark: Mark) {
        marks.write(folder.rowOf(mark))
        marks.fd.sync()
        reached(mark.tMs)
    }

    fun gap(gap: Gap) {
        info = info.copy(gaps = info.gaps + gap)
        reached(gap.toMs)
    }

    fun motion(row: String) = motion.write((row + "\n").toByteArray(Charsets.US_ASCII))

    /** Call often. Writes everything to storage each time five seconds have passed. */
    fun tick(tMs: Long) {
        if (tMs < nextFlush) return
        nextFlush = tMs - tMs % FLUSH_MS + FLUSH_MS
        if (storageLow) reached(tMs) // no messages say how far the drive has come
        raw?.flush()
        motion.flush()
        motionFile.fd.sync()
        checkSpace(tMs)
        saveInfo()
    }

    /**
     * Closes every file even if one of them refuses. The raw log and motion.csv reach storage (synced) before the notes
     * say the drive ended, so an ended drive never lacks its last seconds after the power goes.
     */
    override fun close() {
        if (closed) return
        closed = true
        marks.use {
            motion.use {
                try {
                    motion.flush()
                    motionFile.fd.sync()
                } finally {
                    closeRaw()
                }
            }
        }
        info = info.copy(ended = true)
        saveInfo()
    }

    private fun saveInfo() {
        info = info.copy(frames = frames, damagedLines = damaged, lengthMs = lengthMs)
        folder.writeInfo(info)
    }

    private fun reached(tMs: Long) {
        if (tMs > lengthMs) lengthMs = tMs
    }

    private fun checkSpace(tMs: Long) {
        val low = freeBytes() < NEARLY_FULL_BYTES
        if (low == storageLow) return
        storageLow = low
        if (low) {
            closeRaw()
            fullSince = tMs
            info = info.copy(rawStoppedAtMs = info.rawStoppedAtMs ?: tMs)
        } else {
            gap(Gap(fullSince, tMs, "full"))
        }
    }

    private fun closeRaw() {
        val open = raw
        raw = null
        open?.close()
    }

    private companion object {
        const val NEARLY_FULL_BYTES = 500_000_000L
    }
}
