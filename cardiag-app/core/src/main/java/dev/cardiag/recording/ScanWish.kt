package dev.cardiag.recording

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

/**
 * The one press waiting for the car, by [ScanWish]'s rules, kept outside any screen: a screen made again (the small
 * window, a turn of the phone) sees the same press, never a new one (D49, D54). It is met once: it is let go before its
 * scan is started with [start], so no later state starts a second scan without another tap. [now] is the car's state.
 */
class ScanPress(
    private val now: () -> ScanState,
    /** A clock in ms that never jumps; a press older than [MOST_WAIT_MS] is dropped. */
    private val clock: () -> Long,
    private val start: (parked: Boolean?, engineRunning: Boolean?, scan: String?, longSweep: Boolean) -> Unit,
) {
    /** New scan session ([scan] null), play on the scan [scan], or its long sweep. */
    data class Wish(val scan: String?, val longSweep: Boolean)

    private val mutableWish = MutableStateFlow<Wish?>(null)
    @Volatile private var pressedAt = 0L

    /** The press not yet met; null when none is. */
    val wish: StateFlow<Wish?> = mutableWish.asStateFlow()

    /** A press, in place of any not yet met; it starts the scan at once if the car allows. */
    fun press(scan: String?, longSweep: Boolean = false) {
        pressedAt = clock()
        mutableWish.value = Wish(scan, longSweep)
        step(now())
    }

    /** The car's state [s] changed: the press is kept, met or dropped; one older than [MOST_WAIT_MS] is dropped. */
    fun step(s: ScanState) {
        val w = mutableWish.value ?: return
        // the deadline is for waiting on the car; the two questions of an unknown car wait on the user
        if (!s.needsAnswers && clock() - pressedAt > MOST_WAIT_MS) { mutableWish.compareAndSet(w, null); return }
        val next = ScanWish.step(s, wanted = true)
        if (next.wanted || !mutableWish.compareAndSet(w, null)) return
        if (next.start) start(null, null, w.scan, w.longSweep)
    }

    /** The two answers of a car the app does not know meet the press. Nothing without one. */
    fun answer(parked: Boolean, engineRunning: Boolean) {
        val w = mutableWish.value ?: return
        if (mutableWish.compareAndSet(w, null)) start(parked, engineRunning, w.scan, w.longSweep)
    }

    /** The user left the scan: nothing is sent for it. */
    fun drop() {
        mutableWish.value = null
    }

    companion object {
        /** A press that has waited this long for the car is let go: a scan never starts long after the tap, unseen. */
        const val MOST_WAIT_MS = 15_000L
    }
}
