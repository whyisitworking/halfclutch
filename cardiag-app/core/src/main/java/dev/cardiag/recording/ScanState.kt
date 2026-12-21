package dev.cardiag.recording

import dev.cardiag.asking.ScanPlan
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanStatus

/** Everything the screens need to know about scanning the car, now. Set by the [Recorder]'s scan side and its clerk. */
data class ScanState(
    val running: Boolean = false,
    /** The Scan button may be pressed. */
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
    /** What the user should do next, if anything. */
    val next: NextStep? = null,
    /** A car the app does not know: Scan needs "parked?" and "engine running?" first. */
    val needsAnswers: Boolean = false,
    /** The scan's own status, as on storage; null before any scan in this run of the app. */
    val status: ScanStatus? = null,
    /** Null until known. */
    val firstCheck: FirstCheck? = null,
    /** What the scan is doing, the first check until its verdict; null before it began. */
    val phase: ScanPlan.Phase? = null,
    /** In the sweep: questions taken of the sweep's own [partTotal]. */
    val part: Int = 0,
    val partTotal: Int = 0,
    /** The request ids of the modules found so far, in the order found. */
    val found: List<Int> = emptyList(),
    /** The scan whose files are open for writing, which must not be shared yet; null when none is. */
    val open: String? = null,
)

/** Why the Scan button may not be pressed, or why the last press was refused. */
enum class ScanRefusal {
    NO_BOARD, BOARD_TOO_OLD, NOWHERE_TO_KEEP, CAR_SILENT,
    /** The car's ids are not settled yet. */
    LISTENING,
    /** The car the app knows, whose speed is not heard yet. */
    READING_SPEED,
    MOVING,
    /** The user said the car the app does not know is not parked. */
    NOT_PARKED,
}

/** What the user should do next. */
enum class NextStep {
    /** A scan with the engine off is done, and the car has none with it running. */
    START_ENGINE_AND_SCAN_AGAIN,
    /** The long part of a scan is next, and the engine is off. */
    START_ENGINE_FOR_LONG_PART,
}
