package dev.cardiag.recording

import dev.cardiag.live.Instruments
import kotlinx.coroutines.flow.StateFlow

/** What the app has to do with a board right now. */
enum class Link { NONE, NEEDS_PERMISSION, CONNECTING, NOT_OUR_BOARD, TOO_OLD, SILENT, LISTENING }

/** Everything about the adapter and the recording that others need to know. [link], [demo], [auto], [strange], [settled]
 * and [unrecordedSinceMs] are set by the [Recorder], the rest by the [DriveClerk]. */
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
    /** The last drive was stopped by a fault in the app, not by storage. */
    val appFault: Boolean = false,
    /** A drive is recorded by itself once the car moves off (D71). */
    val auto: Boolean = false,
    /** The drive being recorded began by itself. */
    val byItself: Boolean = false,
    /** Since when the car drives without being recorded, because [auto] is off; null once a drive is recorded or the engine was off. */
    val unrecordedSinceMs: Long? = null,
    /** This drive was recorded or stopped by hand: nothing records itself until the engine has been off. */
    val settled: Boolean = false,
    /** A car this app cannot read: nobody can tell when it moves off, so nothing records itself in it. */
    val strange: Boolean = false,
    /** Goes up whenever the drives on storage have changed. */
    val drives: Int = 0,
) {
    /** An adapter, or a sample, is being read: the screen is awake. */
    val connected get() = link == Link.LISTENING || link == Link.SILENT

    /** The car is awake, and a drive records itself as soon as it moves off. */
    val awaitsDrive get() = auto && !settled && !strange && !recording && !demo && link == Link.LISTENING

    /** The phone must not dim: the adapter is there, or a drive is being recorded. */
    val keepsAwake get() = (connected && !demo) || recording
}

/** All the screens need to know about a car, live. */
interface LiveSource : Instruments {
    val state: StateFlow<RecorderState>
}

/** All the Scan screens need to know about scanning the car, now. */
interface ScanSource {
    val scan: StateFlow<ScanState>
}
