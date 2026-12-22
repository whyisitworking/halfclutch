package dev.cardiag.ui

import dev.cardiag.check.CheckState
import dev.cardiag.coach.CoachState
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState

/**
 * What the live screen remembers from one moment to the next, timed by [nowMs]: the drive saved last, since when a
 * cable is out, a car says nothing or something went wrong, and the bar's notice for 1.8 s once a mark or words are really on storage. It is
 * told of every change with [follow], whether or not the screen is shown. A notice is not told again when the screen is
 * shown again: each time it is, it asks with a new [Showing]. On the screen's thread only.
 */
class LiveModel(private val nowMs: () -> Long) {
    /** One time the screen is shown; what was marked before it is not told. */
    class Showing

    /** A recording that was saved, [lengthMs] long; [coached] if the coach was watching, so that its result is this drive's. */
    internal data class Ended(val atMs: Long, val lengthMs: Long, val coached: Boolean)

    /** The drive saved last, until another is recorded, the coach's next drive begins or an adapter is plugged in again. */
    internal var ended: Ended? = null
        private set

    /** Since when the drive being recorded waits for its cable. */
    internal var pausedAtMs: Long? = null
        private set

    /** Since when the adapter is there and hears nothing. */
    internal var quietSinceMs: Long? = null
        private set

    /** Since when storage or the app itself is in [trouble]. */
    internal var troubleSinceMs: Long? = null
        private set

    private var checked: CheckState = CheckState.Waiting
    /** The check's last answer, while the car it is about may be heard again. */
    private var answer: CheckState? = null
    /** Since when the link and the check have both been as they are. */
    private var asNowSinceMs = 0L

    private var recorder = RecorderState()
    private var driving = false
    /** The coach watched some of the drive being recorded. */
    private var coached = false

    private var noticeShowing: Showing? = null
    private var seen: Kept? = null
    private var news: String? = null
    private var newsUntilMs = Long.MIN_VALUE

    fun follow(state: RecorderState, coach: CoachState, check: CheckState) {
        val before = recorder
        val savedMs = state.savedMs
        if (state.recording) coached = coach.driving || before.recording && coached
        when {
            state.recording -> ended = null
            before.recording -> ended = savedMs?.let { Ended(nowMs(), it, coached) }
            state.connected && !before.connected || coach.driving && !driving -> ended = null
        }
        pausedAtMs = if (state.paused) pausedAtMs ?: nowMs() else null
        quietSinceMs = if (state.link == Link.SILENT) quietSinceMs ?: nowMs() else null
        troubleSinceMs = trouble(state)?.let { if (it == trouble(before)) troubleSinceMs ?: nowMs() else nowMs() }
        if (check != checked || state.link != before.link) asNowSinceMs = nowMs()
        checked = check
        if (check != CheckState.Waiting) answer = check.takeIf { it != CheckState.Checking } else if (!state.connected) answer = null
        recorder = state
        driving = coach.driving
    }

    /**
     * The engine check as the screen tells it. The check forgets a car as soon as it is silent and gives its answer back
     * when the car is heard again within a minute; between the two its last answer stands, so the words don't change
     * back and forth.
     */
    internal fun check(): CheckState {
        val stands = if (recorder.link == Link.SILENT) SILENCE_MS else BACK_MS
        return if (checked == CheckState.Waiting && nowMs() - asNowSinceMs < stands) answer ?: checked else checked
    }

    /** What the bar says for a moment, from what is [kept] now; null when nothing new was done [showing] the screen. */
    internal fun notice(kept: Kept, showing: Showing): String? {
        if (showing !== noticeShowing) {
            noticeShowing = showing
            seen = kept
            news = null
        }
        val before = seen
        if (kept != before) {
            news = before?.let { notice(it, kept) }
            seen = kept
            newsUntilMs = nowMs() + NOTICE_MS
        }
        return news.takeIf { nowMs() < newsUntilMs }
    }

    private companion object {
        const val NOTICE_MS = 1_800L
        /** As long as the check keeps its answer for a silent car, and how soon it gives it back. */
        const val SILENCE_MS = 60_000L
        const val BACK_MS = 1_000L
    }
}
