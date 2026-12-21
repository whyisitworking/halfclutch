package dev.cardiag.recording

import dev.cardiag.asking.ScanProgress
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanStatus

/** Everything the screens need to know about scanning the car, now. Set by the [Recorder]'s scan side and its clerk. */
data class ScanState(
    val running: Boolean = false,
    /** A scan may be started (New scan session, Continue). */
    val canStart: Boolean = false,
    /** Why it may not, or why the last press was refused. */
    val why: ScanRefusal? = null,
    val engine: ScanEngine? = null,
    /** Questions with an answer kept, in the scan being run or the last one. */
    val asked: Int = 0,
    /** An estimate of all the questions, growing as the scan learns what to ask. */
    val total: Int = 0,
    val modules: Int = 0,
    /** Positive replies. */
    val answers: Int = 0,
    /** A car the app does not know: a scan needs "parked?" and "engine running?" first. */
    val needsAnswers: Boolean = false,
    /** The scan's own status, as on storage; null before any scan in this run of the app. */
    val status: ScanStatus? = null,
    /** Null until known. */
    val firstCheck: FirstCheck? = null,
    /** The scan whose files are open for writing, which must not be shared yet; null when none is. */
    val open: String? = null,
    /** The scan in hand, or the last one run in this run of the app (D54); null before any. */
    val id: String? = null,
    /** Where the scan in hand stands, step by step (D54); null before it began. */
    val progress: ScanProgress? = null,
    /** The scan in hand is in its optional long sweep (D54). */
    val longSweep: Boolean = false,
    /** Before Continue, the car is being asked its VIN, to make sure it is the same car (D54). */
    val verifying: Boolean = false,
    /** About how long the part being run has left, from the pace measured so far; null when not known. */
    val secondsLeft: Int? = null,
)

/** Why a scan may not be started, or why the last press was refused. */
enum class ScanRefusal {
    NO_BOARD, BOARD_TOO_OLD, NOWHERE_TO_KEEP, CAR_SILENT,
    /** The car's ids are not settled yet. */
    LISTENING,
    /** The car the app knows, whose speed is not heard yet. */
    READING_SPEED,
    MOVING,
    /** The user said the car the app does not know is not parked. */
    NOT_PARKED,
    /** The long sweep needs the engine running (D54). */
    ENGINE_OFF,
    /** Continue was pressed on a scan of another car (its car key differs). */
    OTHER_CAR,
}
