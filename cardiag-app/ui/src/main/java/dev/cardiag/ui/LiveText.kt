package dev.cardiag.ui

import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.recording.RecorderState
import dev.cardiag.words.Hearing
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** The numbers and the sentence below a past drive's engine. */
internal data class Readout(
    val numbers: List<Pair<String, String>>,
    val sentence: String,
    /** What to know about it, if anything. */
    val detail: String = "",
)

/** What is shown of a past drive at one moment. [heat] is how red the engine looks, so that the words say what the eye sees. [waiting] means that moment is still being read. */
internal fun replayReadout(s: LiveSnapshot, heat: Float, waiting: Boolean, locale: Locale = Locale.getDefault()) = Readout(
    numbers = numbers(s, NumberFormat.getIntegerInstance(locale)),
    sentence = doing(s, heat) ?: when { s.unreadable -> "This car is new to Cardiag."; waiting -> "One moment."; else -> "Nothing was recorded here." },
    detail = if (s.unreadable) "Its messages can be recorded, but not read yet." else "",
)

/** Messages come, but from a car that is not the one the app can read. */
private val LiveSnapshot.unreadable get() = known == false && framesPerSecond > 0

private fun numbers(s: LiveSnapshot, number: NumberFormat): List<Pair<String, String>> = when {
    s.unreadable -> listOf(
        number.format(s.framesPerSecond) to "messages/s",
        "${s.types}" to "types",
        number.format(s.errors) to if (s.errors == 1) "error" else "errors",
    )
    else -> listOf(
        // engine speed to the nearest ten; a dash for what is not known
        (s.engine?.let { number.format((it / 10).roundToInt() * 10) } ?: "–") to "rpm",
        (s.speed?.let { "${it.roundToInt()}" } ?: "–") to "km/h",
        (s.coolant?.let { "${it.roundToInt()}" } ?: "–") to "°C coolant",
    )
}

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
    else -> ""
}

/** What has been kept of this drive's moments, and whether the driver is being listened to. */
internal data class Kept(val marks: Int, val words: Int, val wordsLost: Int, val hearing: Hearing)

/** What the bar says for a moment, once what was asked is really done; null if nothing new was. */
internal fun notice(before: Kept, after: Kept): String? = when {
    after.words > before.words -> "Words saved"
    after.wordsLost > before.wordsLost -> "Words not saved"
    after.hearing.endedWith(Hearing.Problem.NOTHING_HEARD, before.hearing) -> "Nothing heard"
    after.hearing.endedWith(Hearing.Problem.NO_MICROPHONE, before.hearing) -> "Microphone is off"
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
internal data class Can(val scan: Boolean, val coach: Boolean, val record: Boolean)

/** Scan opens for a car to scan, or for past scans to look at. */
internal fun can(r: RecorderState, middle: Middle, anyScans: Boolean) = Can(scan = r.connected || anyScans, coach = middle != Middle.NEW_CAR, record = r.connected)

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
