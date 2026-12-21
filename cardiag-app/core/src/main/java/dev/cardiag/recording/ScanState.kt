package dev.cardiag.recording

/** Everything the screens need to know about scanning the car, now. Set by the [Recorder]'s scan side and its clerk. */
data class ScanState(
    val running: Boolean = false,
    /** The Scan button may be pressed. */
    val canStart: Boolean = false,
    /** Why it may not, or why the last press was refused. */
    val why: String? = null,
    /** "off" or "running": read from the car it knows, or as the user said for another. */
    val engine: String? = null,
    /** Questions with an answer kept, in the scan being run or the last one. */
    val asked: Int = 0,
    /** An estimate of all the questions, growing as the scan learns what to ask. */
    val total: Int = 0,
    val modules: Int = 0,
    /** Positive replies. */
    val answers: Int = 0,
    /** What the user should do next, if anything. */
    val next: String? = null,
    /** A car the app does not know: Scan needs "parked?" and "engine running?" first. */
    val needsAnswers: Boolean = false,
    /** The scan's own status, as on storage: "running", "paused: <why>" or "done"; null before any scan in this run of the app. */
    val status: String? = null,
    /** "passed", "failed: <why>", "not needed"; null until known. */
    val firstCheck: String? = null,
    /** What the scan is doing: "first check", "sweep" (finding modules) or "modules"; null before it began. */
    val phase: String? = null,
    /** In the sweep: questions taken of the sweep's own [partTotal]. */
    val part: Int = 0,
    val partTotal: Int = 0,
    /** The request ids of the modules found so far, in the order found. */
    val found: List<Int> = emptyList(),
    /** The scan whose files are open for writing, which must not be shared yet; null when none is. */
    val open: String? = null,
)
