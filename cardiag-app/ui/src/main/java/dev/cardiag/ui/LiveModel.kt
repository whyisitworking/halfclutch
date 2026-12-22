package dev.cardiag.ui

import dev.cardiag.recording.RecorderState

/**
 * What the live screen holds for a moment, timed by [nowMs]: "Saved" for 4 s after a drive ends, once per drive, and
 * the button's notice for 1.8 s once a mark or words are really on storage. Neither is told again when the screen is
 * shown again: each time it is, it asks with a new [Showing]. Read on the screen's thread only.
 */
class LiveModel(private val nowMs: () -> Long) {
    /** One time the screen is shown; what happened before it is not told. */
    class Showing

    private var savedShowing: Showing? = null
    private var noticeShowing: Showing? = null
    private var recording = false
    private var recordedHere = false
    private var savedUntilMs = Long.MIN_VALUE
    private var seen: Kept? = null
    private var news: String? = null
    private var newsUntilMs = Long.MIN_VALUE

    /** [state], without its saved time unless it is being recorded or has just been saved [showing] the screen. */
    internal fun saved(state: RecorderState, showing: Showing): RecorderState {
        if (showing !== savedShowing) {
            savedShowing = showing
            recording = state.recording
            recordedHere = state.recording
            savedUntilMs = Long.MIN_VALUE
        }
        if (state.recording != recording) {
            recording = state.recording
            if (recording) { recordedHere = true; savedUntilMs = Long.MIN_VALUE } else if (recordedHere) savedUntilMs = nowMs() + SAVED_MS
        }
        return if (state.recording || nowMs() < savedUntilMs) state else state.copy(savedMs = null)
    }

    /** What the button says for a moment, from what is [kept] now; null when nothing new was done [showing] the screen. */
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
        const val SAVED_MS = 4_000L
        const val NOTICE_MS = 1_800L
    }
}
