package dev.cardiag.ui

import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.live.LiveSnapshot
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** Every word on the live screen at one moment. */
data class LiveText(
    val status: String,
    val clock: String,
    val demo: Boolean,
    val numbers: List<Pair<String, String>>,
    val sentence: String,
    val detail: String,
    val mainButton: String,
    val stopVisible: Boolean,
)

/** Recording changes the status, the clock and the buttons, and nothing else (D31). */
fun liveText(state: RecorderState, s: LiveSnapshot, nowMs: Long, locale: Locale = Locale.getDefault()): LiveText {
    val number = NumberFormat.getIntegerInstance(locale)
    val rpm = s.engineRpm
    val load = s.load
    val full = load != null && s.railBar != null && s.coolantC != null && rpm != null && !s.likelySpeed
    val (sentence, detail) = when {
        state.paused -> "The cable came out." to "Plug it back in within a minute and the same recording carries on."
        state.storageFailed -> "The drive could not be saved." to "Check the space on this phone, then press Record again."
        state.storageLow -> "Less than 500 MB left." to "Your marks and readings are still saved, but not every message from the car."
        state.link == Link.SILENT -> "The car has gone quiet." to "This is normal when the ignition is off."
        !full -> "Listening only." to "The parked check unlocks the rest."
        else -> when {
            rpm!! < RUNNING_RPM -> "Hearing your car."
            load!! >= .7f -> "Working hard."
            rpm < IDLE_RPM -> "Idling, steady."
            else -> "Cruising."
        } to "${number.format(s.frames)} messages, ${s.types} types, ${errors(s.errors)}"
    }
    return LiveText(
        status = when {
            state.paused -> "Recording paused"
            state.recording -> "Recording"
            state.savedMs != null -> "Saved, ${clock(state.savedMs)}"
            else -> "Not recording"
        },
        clock = if (state.recording) clock(nowMs - state.sinceMs) else "",
        demo = state.demo,
        numbers = if (full) listOf(
            number.format((rpm!! / 10).roundToInt() * 10) to "rpm",
            number.format(s.railBar) to "bar, fuel rail",
            "${s.coolantC}" to "°C coolant",
        ) else listOf(
            number.format(s.framesPerSecond) to "messages a second",
            "${s.types}" to "types",
            number.format(s.errors) to if (s.errors == 1) "error" else "errors",
        ),
        sentence = sentence,
        detail = detail,
        mainButton = if (state.recording) "Something felt off" else "Record",
        stopVisible = state.recording,
    )
}

internal fun errors(n: Int) = when (n) { 0 -> "no errors"; 1 -> "1 error"; else -> "$n errors" }

/** 00:42, or 1:02:05 from an hour on. */
internal fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s < 3600) "%02d:%02d".format(Locale.ROOT, s / 60, s % 60) else "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
}

internal const val RUNNING_RPM = 40f
internal const val IDLE_RPM = 1000f
