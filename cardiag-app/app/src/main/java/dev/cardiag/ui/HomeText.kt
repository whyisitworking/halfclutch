package dev.cardiag.ui

import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.live.LiveSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class HomeAction { DEMO, LIVE, END_DRIVE, ALLOW }

data class HomeText(
    val status: String,
    val connected: Boolean,
    val heading: String,
    val sentence: String,
    val drives: String,
    val scan: String,
    val button: String,
    val action: HomeAction,
)

fun homeText(
    state: RecorderState, s: LiveSnapshot, car: String, drives: Int, lastDriveMs: Long?, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(),
): HomeText {
    val (heading, sentence) = when {
        state.paused -> "The cable came out." to "Your drive is safe. Plug it back in within a minute and the same recording carries on."
        state.storageFailed -> "The drive could not be saved." to "Check the space on this phone, then press Record again."
        state.storageLow -> "Less than 500 MB left." to "The app still saves your marks and readings, but no longer every message from the car."
        state.link == Link.NOT_OUR_BOARD -> "This isn’t a Cardiag board." to "Something else is plugged in. The app has left it alone."
        state.link == Link.TOO_OLD -> "This board needs newer software." to "Update the board, then plug it in again."
        state.link == Link.NEEDS_PERMISSION -> "Allow Cardiag to use the board." to "Android asks once. Tick “always” and the app will open by itself when you plug it in."
        state.link == Link.CONNECTING -> "Meeting the board." to "This takes a moment."
        state.demo -> "The demo is running." to "Nothing in it comes from a car."
        state.link == Link.SILENT -> "The car has gone quiet." to "This is normal when the ignition is off. Switch it on and the engine will wake."
        state.link == Link.LISTENING -> "Your $car is awake." to running(s)
        else -> "Plug in the board to wake the engine." to "Connect it to this phone, then switch on the ignition."
    }
    val connected = state.link == Link.LISTENING || state.link == Link.SILENT
    val action = when { state.paused -> HomeAction.END_DRIVE; connected -> HomeAction.LIVE; state.link == Link.NEEDS_PERMISSION -> HomeAction.ALLOW; else -> HomeAction.DEMO }
    return HomeText(
        status = when {
            state.paused -> "Recording paused"
            state.recording -> if (state.demoDrive) "Recording demo" else "Recording"
            state.demo -> "Demo"
            state.link == Link.CONNECTING -> "Connecting"
            connected -> "Connected"
            else -> "Not connected"
        },
        connected = connected,
        heading = heading,
        sentence = sentence,
        drives = drivesText(drives, lastDriveMs, nowMs, zone),
        scan = if (connected) "Do the parked check first" else "Connect the board first",
        button = when (action) { HomeAction.END_DRIVE -> "End the drive now"; HomeAction.LIVE -> "Open live view"; HomeAction.DEMO -> "Watch a demo drive"; HomeAction.ALLOW -> "Ask Android" },
        action = action,
    )
}

private fun running(s: LiveSnapshot): String {
    val rpm = s.engineRpm ?: 0f
    return when {
        rpm < RUNNING_RPM -> if (s.errors == 0) "The ignition is on and the engine is off." else "The engine is off, with ${errors(s.errors)}."
        rpm < IDLE_RPM -> "Idling, with ${errors(s.errors)}."
        else -> "Running, with ${errors(s.errors)}."
    }
}

private fun drivesText(drives: Int, lastDriveMs: Long?, nowMs: Long, zone: ZoneId): String {
    if (drives == 0 || lastDriveMs == null) return "None yet"
    val day = Instant.ofEpochMilli(lastDriveMs).atZone(zone).toLocalDate()
    val whenText = dayText(day, Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate())
    val said = if (whenText == "today" || whenText == "yesterday") whenText else "on $whenText"
    return if (drives == 1) "1 drive, $said" else "$drives drives, the last one $said"
}

internal fun dayText(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "today"
    today.minusDays(1) -> "yesterday"
    else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH))
}
