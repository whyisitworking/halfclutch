package dev.cardiag.recording

/**
 * A press of New scan session, Continue or Start long sweep, kept until the car allows a scan (D49 ruling W, D54). Only
 * the short wait to know the car keeps it; anything that needs the user (stop the car, plug in, park) drops it, and then
 * nothing is sent without another tap. Opening the Scans list or a scan never sends anything by itself.
 */
object ScanWish {
    /** What a wish becomes in state [s]: whether it is still [Step.wanted], and whether to [Step.start] the scan now. */
    fun step(s: ScanState, wanted: Boolean): Step = when {
        s.running || !wanted -> Step(wanted = false, start = false)
        s.canStart && !s.needsAnswers -> Step(wanted = false, start = true)
        // another car: its two questions stand until it is started or refused
        s.canStart -> Step(wanted = true, start = false)
        s.why == null || s.why == ScanRefusal.LISTENING || s.why == ScanRefusal.READING_SPEED -> Step(wanted = true, start = false)
        else -> Step(wanted = false, start = false)
    }

    data class Step(val wanted: Boolean, val start: Boolean)
}
