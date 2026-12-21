package dev.cardiag.recording

/**
 * A press of Scan, Continue or Scan again, kept until the car allows a scan (D49, ruling W). Only the short wait to
 * know the car keeps it; anything that needs the user (stop the car, plug in, park) drops it, and then nothing is sent
 * without another tap. A scan paused or done in this run of the app is shown as it is: opening the screen sends nothing.
 */
object ScanWish {
    /** Opening the Scan screen is a press of Scan only when this run of the app has no scan to show. */
    fun onOpen(s: ScanState): Boolean = s.status == null && !s.running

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
