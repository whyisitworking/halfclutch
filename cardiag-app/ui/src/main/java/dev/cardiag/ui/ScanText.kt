package dev.cardiag.ui

import dev.cardiag.asking.ModuleProgress
import dev.cardiag.asking.ScanProgress
import dev.cardiag.board.BoardSession
import dev.cardiag.recording.PastScan
import dev.cardiag.recording.ScanRefusal
import dev.cardiag.recording.ScanState
import dev.cardiag.scan.CheckFail
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Every word the Scans list and a scan session say (D54), from the scan's state alone. Laid out as website/page.html.
 */

/** One scan as the screens show it: the scan in hand, live, or a past one from storage. */
internal data class ScanView(
    val id: String?,
    val startedAtMs: Long?,
    val status: ScanStatus?,
    val running: Boolean,
    val progress: ScanProgress?,
    val firstCheck: FirstCheck?,
    val engine: ScanEngine?,
    /** Positive replies; null until counted. */
    val answers: Int?,
    /** Its long sweep was started. */
    val longSweep: Boolean,
    val verifying: Boolean = false,
    val secondsLeft: Int? = null,
    /** The engine computer's request id the first check went to, if known: its row is called "Engine". */
    val engineId: Int? = null,
) {
    /** The scan's own steps are over: done, or stopped for good by a failed first check. */
    val mainDone: Boolean get() = (progress?.step ?: 0) >= 4 || progress?.firstCheckFailed == true || (status == ScanStatus.Done && !longSweep)
    val checkFailed: Boolean get() = firstCheck is FirstCheck.Failed || progress?.firstCheckFailed == true

    companion object {
        fun live(s: ScanState, engineId: Int?) = ScanView(
            s.id, s.id?.let(::startOf), s.status, s.running, s.progress, s.firstCheck, s.engine, s.answers, s.longSweep,
            s.verifying, s.secondsLeft, engineId,
        )

        fun past(p: PastScan) = ScanView(
            p.info.id, p.info.startedAtMs, p.info.status, false, p.progress, p.info.firstCheck, p.info.engine, p.answers,
            p.info.longSweep, engineId = p.engineId ?: p.info.engineId?.toIntOrNull(16),
        )

        /** A scan's id is the time it started, perhaps with "-2" after it. */
        private fun startOf(id: String) = id.substringBefore('-').toLongOrNull()
    }
}

/** The title of a scan: its day and time, as History names a drive ("Today, 9:15 pm", "22 December, 1:36 am"). */
internal fun scanTitle(startedAtMs: Long?, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
    if (startedAtMs == null) return "New scan"
    val at = Instant.ofEpochMilli(startedAtMs).atZone(zone)
    return "${dayText(at.toLocalDate(), today)}, ${at.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)).lowercase()}"
}

// ---- the Scans list

/** A row of the Scans list: the right-hand word, the grey line, and the three step bars from 0 to 1 (D54). */
internal data class ScanRow(val word: String, val running: Boolean, val line: String, val bars: List<Float>)

internal fun scanRow(v: ScanView): ScanRow {
    val p = v.progress
    val step = p?.step ?: 1
    val bars = listOf(1, 2, 3).map { n ->
        when {
            v.mainDone && !v.checkFailed -> 1f
            n < step -> 1f
            n > step -> 0f
            p == null -> 0f
            n == 2 -> fraction(p.sweepAsked, p.sweepTotal)
            n == 3 -> fraction(p.readAsked, p.readTotal)
            else -> 0f
        }
    }
    return when {
        v.running -> ScanRow("Running", true, if (v.longSweep && v.mainDone) "Long sweep · ${longCount(p)}" else "Step $step of 3 · ${stepName(step)}", bars)
        v.checkFailed -> ScanRow("Stopped", false, "The first check failed: nothing more was asked", bars)
        v.status == ScanStatus.Done -> ScanRow("Complete", false, doneLine(v), bars)
        else -> {
            val why = (v.status as? ScanStatus.Paused)?.why
            val at = if (v.mainDone) "At the long sweep" else "At step $step of 3"
            ScanRow("Stopped", false, "$at · ${pauseWords(why).first.lowercase()}", bars)
        }
    }
}

private fun doneLine(v: ScanView) = buildList {
    add(count(v.progress?.modules?.size ?: 0, "module"))
    v.answers?.let { add(count(it, "answer")) }
    if (v.progress?.mode22?.isNotEmpty() == true) add(if (v.longSweep) "long sweep done" else "long sweep not run")
}.joinToString(" · ")

private fun fraction(a: Int, b: Int) = if (b <= 0) 0f else (a.toFloat() / b).coerceIn(0f, 1f)

private fun stepName(step: Int) = when (step) {
    1 -> "checking the car"
    2 -> "finding modules"
    else -> "reading the modules"
}

/** The words over the list when it is empty, or when nothing can be started. */
internal fun listLead(connected: Boolean, empty: Boolean): String? = when {
    !connected -> "Plug in the adapter to start a scan."
    empty -> "No scans yet. Tap New scan session to scan the car. Nothing is sent to the car until you do."
    else -> null
}

// ---- a session

/** The bold status and the grey line under it ("" for none). */
internal data class SessionText(val status: String, val hint: String)

/**
 * What a session says on top. [s] is the live state; [view] the scan shown. [wanted]: a scan was asked for and has not
 * started; [canGoOn]: play may be pressed now.
 */
internal fun sessionText(view: ScanView?, s: ScanState, wanted: Boolean, parked: Boolean?): SessionText {
    if (wanted && !s.running && s.needsAnswers) {
        val notParked = parked == false || s.why == ScanRefusal.NOT_PARKED
        return if (notParked) SessionText(PARK_FIRST, "The scan goes no further without a yes") else SessionText("New car · nothing sent yet", "Two questions first")
    }
    if (view == null || (view.status == null && !view.running)) {
        val why = s.why ?: return SessionText("Ready to scan", "Nothing is sent to the car until you start")
        return refused(why, wanted)
    }
    val p = view.progress
    if (view.running) {
        if (view.verifying) return SessionText("Checking it is the same car", "Asking the car its VIN, as on this scan")
        if (view.longSweep && view.mainDone) return SessionText("Long sweep · ${hex(p?.longModule ?: p?.mode22?.firstOrNull() ?: 0)}", "${engineWords(view.engine)} · ${timeLeft(view.secondsLeft)}")
        val step = p?.step ?: 1
        return SessionText("Step $step of 3 · ${stepName(step)}", "${engineWords(view.engine)} · ${timeLeft(view.secondsLeft)}")
    }
    if (view.checkFailed) return SessionText("Scan stopped · first check failed", failedHint((view.firstCheck as? FirstCheck.Failed)?.why))
    return when (val status = view.status) {
        ScanStatus.Done -> SessionText(
            "Scan complete · ${count(p?.modules?.size ?: 0, "module")}" + (view.answers?.let { " · ${count(it, "answer")}" } ?: ""),
            when {
                p?.mode22.isNullOrEmpty() -> "No module takes Mode 22, so there is no long sweep"
                view.longSweep -> "The long sweep is done too"
                else -> "The long sweep below is optional"
            },
        )
        is ScanStatus.Paused -> {
            val (bold, grey) = pauseWords(status.why)
            // a paused scan that cannot go on yet: what would let it
            val blocked = s.why?.takeIf { !s.canStart && !s.running }?.let(::continueHint)
            SessionText("Paused · ${bold.lowercase()}", blocked ?: grey)
        }
        else -> SessionText("Paused", "Press play to go on where it stopped")
    }
}

/** How a paused scan names why it paused (bold, lower-cased after "Paused · "), and what would let it go on. */
internal fun pauseWords(why: PauseWhy?): Pair<String, String> = when (why) {
    PauseWhy.PULLED_OUT -> "The phone lost the adapter" to "Android said it was unplugged. $KEPT"
    PauseWhy.READ_FAILED -> "The phone could not read from the adapter" to KEPT
    PauseWhy.SEND_FAILED -> "The phone could not send to the adapter" to KEPT
    PauseWhy.NOT_ANSWERING -> "The adapter stopped answering" to "No reply to the phone's checks for about 3 s. $KEPT"
    PauseWhy.UNPLUGGED -> "The link to the adapter dropped" to "This scan was made before the app could tell how. The answers so far are kept. Press play to go on"
    PauseWhy.LET_GO -> "The app let go of the adapter" to "Press play to go on where it stopped"
    PauseWhy.OTHER_CAR -> "A different car is plugged in" to "Its VIN is not this scan's. This scan continues only on the car it started on"
    PauseWhy.VIN_UNREAD -> "The car did not give its VIN" to "This scan continues only once the car shows it is the same one"
    PauseWhy.ENGINE_STOPPED -> "The engine stopped" to "The long sweep needs the engine running. Start it, then press play"
    PauseWhy.BOARD_NOT_READY -> "The adapter was not ready to ask" to "It has not heard the car steadily yet. Press play to try again"
    PauseWhy.SHARING -> "It was being shared" to "Press play once that is done"
    PauseWhy.MOVING -> "The car moved" to "Park the car, then press play"
    PauseWhy.SPEED_UNKNOWN -> "The car's speed was no longer heard" to "Press play once the car is heard again"
    PauseWhy.SILENT -> "The car went quiet" to "Press play once the car talks again"
    PauseWhy.BOARD_FAULT -> "The board could not send" to "Press play to try again"
    PauseWhy.STORAGE -> "The phone could not save the scan" to "Press play to try again"
    PauseWhy.USER, PauseWhy.BOARD_CANNOT_ASK, null -> "You paused it" to "Press play to go on where it stopped"
}

private const val KEPT = "The answers so far are kept. Check the cable, then press play"

private fun timeLeft(seconds: Int?): String {
    if (seconds == null) return "working out the time left"
    val minutes = seconds / 60
    return when {
        minutes < 1 -> "less than a minute left"
        minutes < 90 -> "about ${count(minutes, "minute")} left"
        else -> "about ${count((minutes + 30) / 60, "hour")} left"
    }
}

/** The steps of a session (D54): 1 check the car, 2 find modules, 3 read each module. */
internal enum class StepState { WAITING, RUNNING, PAUSED, DONE, FAILED }

internal data class StepLine(val n: Int, val name: String, val state: StepState, val detail: String, val fraction: Float? = null, val modules: List<ModuleLine> = emptyList())

/** A module in step 3: its id, its name when known, and what is on the right; [now] while it is being asked. */
internal data class ModuleLine(val id: String, val name: String, val right: String, val now: Boolean, val waiting: Boolean)

internal fun steps(v: ScanView?): List<StepLine> {
    val p = v?.progress
    val step = when {
        v == null || p == null -> 0
        v.checkFailed -> 1
        v.mainDone -> 4
        else -> p.step
    }
    fun state(n: Int) = when {
        n == 1 && v?.checkFailed == true -> StepState.FAILED
        n < step -> StepState.DONE
        n > step -> StepState.WAITING
        v?.running == true && !v.verifying -> StepState.RUNNING
        else -> StepState.PAUSED
    }
    val s1 = state(1)
    val first = StepLine(
        1, "Check the car", s1,
        when (s1) {
            StepState.FAILED -> failedHint((v?.firstCheck as? FirstCheck.Failed)?.why)
            StepState.DONE -> if (v?.firstCheck == FirstCheck.NotNeeded) "Passed on an earlier scan" else if (v?.engineId != null) "The engine answered" else "A module answered"
            StepState.RUNNING -> "One question to the engine…"
            else -> "One question to the engine"
        },
    )
    val s2 = state(2)
    val found = p?.modules.orEmpty().map { hex(it.id) }
    val second = StepLine(
        2, "Find modules", s2,
        when (s2) {
            StepState.DONE -> "Found ${found.size}: ${found.joinToString(", ")}"
            StepState.WAITING, StepState.FAILED -> if ((p?.sweepTotal ?: 0) > 0) "Three questions to each of ${number(p!!.sweepTotal / 3)} addresses" else "Three questions to each address from 700 to 7F7"
            else -> "${number(p?.sweepAsked ?: 0)} of ${number(p?.sweepTotal ?: 0)} · " + if (found.isEmpty()) "none found yet" else "found ${found.joinToString(", ")}"
        },
        fraction = if (s2 == StepState.RUNNING || s2 == StepState.PAUSED) fraction(p?.sweepAsked ?: 0, p?.sweepTotal ?: 0) else null,
    )
    val s3 = state(3)
    val rows = if (s3 == StepState.WAITING || s3 == StepState.FAILED) emptyList() else p?.modules.orEmpty().map { moduleLine(it, v, s3) }
    val third = StepLine(
        3, "Read each module", s3,
        when (s3) {
            StepState.DONE -> "${count(p?.modules?.size ?: 0, "module")} · ${count(p?.readAsked ?: 0, "question")}" + (v?.answers?.let { " · ${number(it)} answered" } ?: "")
            StepState.WAITING, StepState.FAILED -> "Every read-only question, one module at a time"
            else -> ""
        },
        fraction = if (s3 == StepState.RUNNING || s3 == StepState.PAUSED) fraction(p?.readAsked ?: 0, p?.readTotal ?: 0) else null,
        modules = rows,
    )
    return listOf(first, second, third)
}

private fun moduleLine(m: ModuleProgress, v: ScanView?, step: StepState): ModuleLine {
    val name = if (m.id == v?.engineId) "Engine" else ""
    return when {
        m.done || step == StepState.DONE -> ModuleLine(hex(m.id), name, "${number(m.asked)} asked", now = false, waiting = false)
        m.asked == 0 && m.asking == null -> ModuleLine(hex(m.id), name, "waiting", now = false, waiting = true)
        m.asked == 0 && v?.running != true -> ModuleLine(hex(m.id), name, "next", now = false, waiting = true)
        else -> ModuleLine(hex(m.id), name, "${serviceName(m.asking)} · ${number(m.asked)} of ${number(m.total)}", now = v?.running == true, waiting = false)
    }
}

private fun serviceName(service: Int?) = when (service) {
    null -> "Starting"
    0x03, 0x07, 0x0A, 0x18, 0x19 -> "Codes"
    0x22 -> "Mode 22 probe"
    else -> "Mode %02X".format(service)
}

/** The optional long sweep under the steps (D54): its heading's second word, what it says, and whether it can start. */
internal data class LongText(val word: String, val text: String, val button: Boolean, val startable: Boolean, val fraction: Float?, val playable: Boolean)

internal fun longText(v: ScanView?, s: ScanState): LongText {
    val p = v?.progress
    val mods = p?.mode22.orEmpty().map(::hex)
    if (v == null || !v.mainDone || v.checkFailed) return LongText(
        "optional",
        "Every Mode 22 id, 0000 to FFFF, of each module that takes the Mode 22 probe in step 3. About an hour for each. It can start once step 3 is done.",
        button = false, startable = false, fraction = null, playable = false,
    )
    if (mods.isEmpty()) return LongText("optional", "No module took the Mode 22 probe, so there is nothing to sweep.", false, false, null, false)
    if (v.longSweep) {
        val done = v.status == ScanStatus.Done
        return if (done) LongText("done", "${number(p?.longTotal ?: 0)} ids of ${mods.joinToString(", ")} asked", false, false, null, false)
        else LongText(
            if (v.running) "running" else "paused",
            "Mode 22, ids 0000 to FFFF, of ${mods.joinToString(", ")} · ${number(p?.longAsked ?: 0)} of ${number(p?.longTotal ?: 0)}",
            button = false, startable = false, fraction = fraction(p?.longAsked ?: 0, p?.longTotal ?: 0), playable = true,
        )
    }
    val engineRuns = s.engine == ScanEngine.RUNNING || s.needsAnswers
    val text = "Every Mode 22 id, 0000 to FFFF, of the module${if (mods.size > 1) "s" else ""} that took the Mode 22 probe: ${mods.joinToString(", ")}. " +
        "About ${count(mods.size, "hour")}. " + if (engineRuns) "Keep the engine running until it is done." else "Start the engine first, so the battery is not drained."
    return LongText("optional", text, button = true, startable = s.canStart && engineRuns, fraction = null, playable = false)
}

// ---- shared

private fun engineWords(engine: ScanEngine?) = when (engine) {
    ScanEngine.OFF -> "Engine off"
    ScanEngine.RUNNING -> "Engine running"
    null -> "Scanning"
}

private fun longCount(p: ScanProgress?) = "${number(p?.longAsked ?: 0)} of ${number(p?.longTotal ?: 0)}"

private const val PARK_FIRST = "Park the car first"

/** A paused scan that cannot go on yet: what would let it. */
private fun continueHint(why: ScanRefusal) = when (why) {
    ScanRefusal.NO_BOARD -> "Plug in the adapter to go on"
    ScanRefusal.MOVING, ScanRefusal.NOT_PARKED -> "Park the car to go on"
    ScanRefusal.BOARD_TOO_OLD -> "Update the board to V${BoardSession.ASKING_VERSION} to go on"
    ScanRefusal.ENGINE_OFF -> "Start the engine to go on with the long sweep"
    ScanRefusal.OTHER_CAR -> "This scan continues only on the car it started on"
    else -> refusalWords(why)
}

private fun failedHint(why: CheckFail?) = when (why) {
    CheckFail.NO_REPLY -> "The engine did not answer; nothing more is asked"
    CheckFail.BUS_DISTURBED -> "The car's messages slowed while it was asked"
    CheckFail.BOARD_FAULT -> "The board could not send; nothing more is asked"
    null -> ""
}

private fun refusalWords(why: ScanRefusal) = when (why) {
    ScanRefusal.NO_BOARD -> "No board"
    ScanRefusal.BOARD_TOO_OLD -> "Board too old to ask"
    ScanRefusal.NOWHERE_TO_KEEP -> "Nowhere to keep scans"
    ScanRefusal.CAR_SILENT -> "The car is silent"
    ScanRefusal.LISTENING -> "Listening to the car…"
    ScanRefusal.READING_SPEED -> "Reading the car's speed…"
    ScanRefusal.MOVING -> "Stop the car first"
    ScanRefusal.NOT_PARKED -> PARK_FIRST
    ScanRefusal.ENGINE_OFF -> "Start the engine first"
    ScanRefusal.OTHER_CAR -> "A different car is plugged in"
}

/** A scan that cannot start: what stops it, and what would let it. */
private fun refused(why: ScanRefusal, wanted: Boolean): SessionText = when (why) {
    ScanRefusal.NO_BOARD -> SessionText("Not connected", "Plug in the adapter to scan")
    ScanRefusal.BOARD_TOO_OLD -> SessionText(refusalWords(why), "Update the board to V${BoardSession.ASKING_VERSION} to scan")
    ScanRefusal.LISTENING, ScanRefusal.READING_SPEED -> SessionText(refusalWords(why), if (wanted) "The scan starts once the car is known" else "Nothing is sent to the car until you start")
    ScanRefusal.MOVING -> SessionText(PARK_FIRST, "Stop the car; nothing is asked while it moves")
    ScanRefusal.CAR_SILENT -> SessionText(refusalWords(why), "The scan can start once the car talks")
    ScanRefusal.NOWHERE_TO_KEEP -> SessionText(refusalWords(why), "The phone's storage could not be opened")
    ScanRefusal.NOT_PARKED -> SessionText(PARK_FIRST, "The scan goes no further without a yes")
    ScanRefusal.ENGINE_OFF -> SessionText(refusalWords(why), "The long sweep needs the engine running")
    ScanRefusal.OTHER_CAR -> SessionText(refusalWords(why), "This scan continues only on the car it started on")
}

private fun hex(id: Int) = "%03X".format(id)

private fun count(n: Int, what: String) = "${number(n)} $what${if (n == 1) "" else "s"}"

/** Grouped as the page does (en-IN): 66,736 and 1,31,072. */
internal fun number(n: Int): String {
    val digits = kotlin.math.abs(n.toLong()).toString()
    if (digits.length <= 3) return if (n < 0) "-$digits" else digits
    val head = digits.dropLast(3)
    val pairs = head.reversed().chunked(2).joinToString(",").reversed()
    return (if (n < 0) "-" else "") + pairs + "," + digits.takeLast(3)
}

/** The word in place of a scan's Share, or of a drive's length ([idle]) while it is being packed. */
internal fun shareWord(id: String, sharing: Sharing, idle: String = "Share"): String = when (id) {
    sharing.packing -> "Packing…"
    sharing.inUse -> "Scan in use"
    sharing.failed -> if (sharing.noRoom) "No room to pack it" else "Could not pack it"
    else -> idle
}
