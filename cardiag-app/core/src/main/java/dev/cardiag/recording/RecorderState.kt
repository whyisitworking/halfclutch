package dev.cardiag.recording

import dev.cardiag.live.Flag
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RecorderStrip
import kotlinx.coroutines.flow.StateFlow

/** What the app has to do with a board right now. */
enum class Link { NONE, NEEDS_PERMISSION, CONNECTING, NOT_OUR_BOARD, TOO_OLD, SILENT, LISTENING }

/**
 * What the screens show. It is only ever shown: nothing decides by reading it back, except which
 * board to open. [link] and [demo] belong to the [Recorder], everything else to the [DriveClerk].
 */
data class RecorderState(
    val link: Link = Link.NONE,
    /** What is being shown is the sample drive, not the car. */
    val demo: Boolean = false,
    val recording: Boolean = false,
    /** The drive being recorded is a demo, whatever has become of the link since. */
    val demoDrive: Boolean = false,
    /** Recording, but the cable is out and the drive waits for it. */
    val paused: Boolean = false,
    /** When the drive being recorded began, on the same clock as everything else. */
    val sinceMs: Long = 0,
    /** The drive being recorded. */
    val driveId: String? = null,
    /** Moments marked and saved in this drive. */
    val marks: Int = 0,
    /** Length of the drive that was just saved. */
    val savedMs: Long? = null,
    /** The phone is nearly full: marks and readings are kept, messages are not. */
    val storageLow: Boolean = false,
    /** The last drive could not be written at all. */
    val storageFailed: Boolean = false,
    /** Goes up whenever the drives on storage have changed. */
    val drives: Int = 0,
)

/** All the screens need to know about a car, live. */
interface LiveSource {
    val state: StateFlow<RecorderState>
    val carTitle: String
    val strip: RecorderStrip
    val history: LineHistory

    /** Everything for one drawn frame. */
    fun snapshot(): LiveSnapshot

    /** The flags on the paper: the user's marks, and what the app noticed by itself. */
    fun flags(): List<Flag>
}
