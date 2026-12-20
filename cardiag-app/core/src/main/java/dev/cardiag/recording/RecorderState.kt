package dev.cardiag.recording

import dev.cardiag.live.Flag
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RecorderStrip
import kotlinx.coroutines.flow.StateFlow

/** What the app has to do with a board right now. */
enum class Link { NONE, NEEDS_PERMISSION, CONNECTING, NOT_OUR_BOARD, TOO_OLD, SILENT, LISTENING }

/** Everything about the adapter and the recording that others need to know. [link] and [demo] are set by the [Recorder], the rest by the [DriveClerk]. */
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
    /** Times the driver spoke about a moment, saved in this drive. */
    val words: Int = 0,
    /** Times the phone could not save them. The drive goes on. */
    val wordsLost: Int = 0,
    /** Length of the drive that was just saved. */
    val savedMs: Long? = null,
    /** The phone is nearly full: marks and readings are kept, messages are not. */
    val storageLow: Boolean = false,
    /** The last drive could not be written at all. */
    val storageFailed: Boolean = false,
    /** Goes up whenever the drives on storage have changed. */
    val drives: Int = 0,
) {
    /** An adapter, or a sample, is being read: the screen is awake. */
    val connected get() = link == Link.LISTENING || link == Link.SILENT
}

/** All the screens need to know about a car, live. */
interface LiveSource {
    val state: StateFlow<RecorderState>
    val carTitle: String
    val redLineRpm: Float
    val strip: RecorderStrip
    val history: LineHistory

    /** Everything for one drawn frame. */
    fun snapshot(): LiveSnapshot

    /** The flags on the paper: the user's marks, and what the app noticed by itself. */
    fun flags(): List<Flag>
}
