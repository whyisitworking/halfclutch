package dev.cardiag.ui

import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.recording.RecorderState
import dev.cardiag.words.Hearing
import java.util.Locale

internal const val HEARING = "Hearing your car."
internal const val ENGINE_OFF = "The ignition is on and the engine is off."

/** What the engine is doing, or null if its speed is not known. */
internal fun doing(s: LiveSnapshot, heat: Float): String? {
    val rpm = s.engine ?: return null
    return when {
        rpm <= RUNNING_RPM -> ENGINE_OFF
        (s.speed ?: 1f) < 1 -> "Idling, steady."
        heat > .6f -> "Working hard."
        heat > .25f -> "Pulling."
        else -> "Cruising."
    }
}

/** What a past drive says about the one being recorded meanwhile, which goes on unseen. */
internal fun recordingElsewhere(state: RecorderState, nowMs: Long) = when {
    state.paused -> "Recording paused"
    state.recording -> "Recording ${clock(nowMs - state.sinceMs)}"
    else -> null
}

/** What has been kept of this drive's moments, and whether the driver is being listened to. */
internal data class Kept(val marks: Int, val words: Int, val wordsLost: Int, val hearing: Hearing, val marksLost: Int = 0)

/** What the bar says for a moment, once what was asked is really done; null if nothing new was. */
internal fun notice(before: Kept, after: Kept): String? = when {
    after.words > before.words -> "Words saved"
    after.wordsLost > before.wordsLost -> "Words not saved"
    after.hearing.endedWith(Hearing.Problem.NOTHING_HEARD, before.hearing) -> "Nothing heard"
    after.hearing.endedWith(Hearing.Problem.NO_MICROPHONE, before.hearing) -> "Microphone is off"
    after.marksLost > before.marksLost -> "Moment not saved"
    after.marks > before.marks -> "Moment saved"
    else -> null
}

private fun Hearing.endedWith(what: Hearing.Problem, before: Hearing) = endings > before.endings && problem == what

/** The middle of the open bar at one moment: what it does, and a smaller [hint] under it; [pressable] while a press does it. */
internal data class MarkWords(val label: String, val hint: String? = null, val pressable: Boolean = true)

/** "Listening…" while the driver is heard, else what was just done ([told]); a drive waiting for its cable has nothing new to mark. */
internal fun markWords(paused: Boolean, listening: Boolean, told: String?) = when {
    listening -> MarkWords("Listening…", "Tap when you’re done")
    told != null -> MarkWords(told, pressable = !paused)
    paused -> MarkWords("Paused", "Stop ends the drive", pressable = false)
    else -> MarkWords("Mark moment", "Hold to speak")
}

/** What the row can do now; the rest is dimmed. */
internal data class Can(val scan: Boolean, val practice: Boolean, val record: Boolean)

/** Scan opens for a car to scan, or for past scans to look at. */
internal fun can(r: RecorderState, middle: Middle, anyScans: Boolean) = Can(scan = r.connected || anyScans, practice = middle != Middle.NEW_CAR, record = r.connected)

/** How long the recording is: it stands still while the cable is out, since [pausedAtMs], and once it is saved. */
internal fun recordedMs(r: RecorderState, pausedAtMs: Long?, nowMs: Long): Long = when {
    !r.recording -> r.savedMs ?: 0
    r.paused && pausedAtMs != null -> pausedAtMs - r.sinceMs
    else -> nowMs - r.sinceMs
}

/** The recording's length for TalkBack, in whole minutes, so that it is not read out every second. */
internal fun spokenTime(paused: Boolean, ms: Long): String {
    val min = ms / 60_000
    return "${if (paused) "Paused" else "Recording"}, ${if (min < 1) "less than a minute" else if (min == 1L) "1 minute" else "$min minutes"}"
}

/** The place in a past drive for TalkBack, in whole minutes too. */
internal fun spokenPlace(ms: Long): String = (ms / 60_000).let { if (it < 1) "In the first minute" else if (it == 1L) "At 1 minute" else "At $it minutes" }

/** The small window's first line. */
internal fun pipTime(r: RecorderState, pausedAtMs: Long?, nowMs: Long): String = when {
    !r.recording -> "Not recording"
    r.paused -> "Paused ${clock(recordedMs(r, pausedAtMs, nowMs))}"
    else -> clock(recordedMs(r, pausedAtMs, nowMs))
}

/** 00:42, or 1:02:05 from an hour on. */
internal fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s < 3600) "%02d:%02d".format(Locale.ROOT, s / 60, s % 60) else "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
}
