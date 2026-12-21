package dev.cardiag.ui

import dev.cardiag.asking.ScanPlan
import dev.cardiag.board.BoardSession
import dev.cardiag.recording.NextStep
import dev.cardiag.recording.ScanRefusal
import dev.cardiag.recording.ScanState
import dev.cardiag.recording.ScanWish
import dev.cardiag.scan.CheckFail
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The word on the right of the Scan screen's bar (D49): words, because three different actions sit in one place. */
enum class ScanAction(val word: String) { PAUSE("Pause"), CONTINUE("Continue"), AGAIN("Scan again") }

/**
 * Everything the Scan screen says, from the scan's state alone (D49, design spec §6): the bold [status], the grey
 * [hint] under it ("" for none), the bar's [action], the [reason] drawn in the Asked part when nothing can be asked,
 * whether the two [questions] of a car the app does not know stand in place of the paper, and whether their Start scan
 * is [startable].
 */
internal data class ScanText(
    val status: String,
    val hint: String,
    val action: ScanAction? = null,
    val reason: String? = null,
    val questions: Boolean = false,
    val startable: Boolean = false,
)

/**
 * [wanted]: a scan was asked for and has not started ([ScanWish]); for a car the app does not know, its questions are
 * shown when [ScanState.needsAnswers]. [parked] and [engineRunning] are their answers so far.
 */
internal fun scanText(s: ScanState, wanted: Boolean, parked: Boolean?, engineRunning: Boolean?): ScanText {
    if (!s.running && s.needsAnswers && wanted) {
        val notParked = parked == false || s.why == ScanRefusal.NOT_PARKED
        return ScanText(
            if (notParked) PARK_FIRST else "New car · nothing sent yet",
            if (notParked) "The scan goes no further without a yes" else "Two questions first",
            questions = true, startable = parked == true && engineRunning != null,
        )
    }
    if (s.running) return ScanText("${engineWords(s.engine)} · ${part(s)}", s.next?.let(::nextWords) ?: runningHint(s), ScanAction.PAUSE)
    val again = ScanAction.AGAIN.takeIf { s.canStart }
    when (val status = s.status) {
        ScanStatus.Done -> {
            val failed = s.firstCheck as? FirstCheck.Failed
            if (failed != null) return ScanText("Scan stopped · first check failed", failedHint(failed.why), again)
            return ScanText("Scan done · ${count(s.modules, "module")} · ${count(s.answers, "answer")}", s.next?.let(::nextWords).orEmpty(), again)
        }
        is ScanStatus.Paused -> {
            // the sweep counts its own questions, so its next one is counted the same way
            val next = if (s.phase == ScanPlan.Phase.SWEEP) s.part + 1 else s.asked + 1
            val hint = s.why?.let(::continueHint) ?: pausedHint(status.why, next)
            return ScanText("Paused · ${part(s)}", hint, ScanAction.CONTINUE.takeIf { s.canStart })
        }
        ScanStatus.Running, null -> Unit
    }
    val why = s.why ?: return ScanText("Ready to scan", "Nothing is sent to the car until you start", ScanAction.AGAIN.takeIf { s.canStart })
    val refusal = refused(why, wanted)
    // a wish dropped: Scan again asks once more, unless no tap could help (no board, or one too old)
    return if (wanted || why in HOPELESS) refusal else refusal.copy(action = ScanAction.AGAIN)
}

private val HOPELESS = setOf(ScanRefusal.NO_BOARD, ScanRefusal.BOARD_TOO_OLD, ScanRefusal.NOWHERE_TO_KEEP)

private const val PARK_FIRST = "Park the car first"

private fun engineWords(engine: ScanEngine?) = when (engine) {
    ScanEngine.OFF -> "Engine off"
    ScanEngine.RUNNING -> "Engine running"
    null -> "Scanning"
}

private fun nextWords(next: NextStep) = when (next) {
    NextStep.START_ENGINE_AND_SCAN_AGAIN -> "Start the engine and scan again"
    NextStep.START_ENGINE_FOR_LONG_PART -> "Start the engine: the next part takes about an hour"
}

/** What the scan has got to: the first check, the sweep with its own count, or the modules' questions of all. */
private fun part(s: ScanState) = when (s.phase) {
    ScanPlan.Phase.FIRST_CHECK -> "first check"
    ScanPlan.Phase.SWEEP -> "finding modules · ${number(s.part)} of ${number(s.partTotal)}"
    null -> "starting"
    ScanPlan.Phase.MODULES, ScanPlan.Phase.DONE -> "${number(s.asked)} of ${number(s.total)} · ${count(s.modules, "module")}"
}

private fun runningHint(s: ScanState) = when (s.phase) {
    ScanPlan.Phase.FIRST_CHECK -> "One question to the engine, then a short wait"
    ScanPlan.Phase.SWEEP -> if (s.found.isEmpty()) "None found yet" else "Found so far: " + s.found.joinToString(", ") { "%03X".format(it) }
    null -> "Nothing is sent before the car is checked"
    ScanPlan.Phase.MODULES, ScanPlan.Phase.DONE -> timeLeft(s.total - s.asked)
}

/** About a tenth of a second a question: 50 ms between them and the car's reply. */
private fun timeLeft(questions: Int): String {
    val minutes = (questions * 0.1 / 60).toInt()
    return when {
        minutes < 1 -> "Less than a minute left"
        minutes < 90 -> "About ${count(minutes, "minute")} left"
        else -> "About ${count((minutes + 30) / 60, "hour")} left"
    }
}

private fun pausedHint(why: PauseWhy?, nextQuestion: Int) = when (why) {
    PauseWhy.SHARING -> "It was being shared; Continue once that is done"
    PauseWhy.MOVING -> "The car moved"
    PauseWhy.SPEED_UNKNOWN -> "The car's speed was no longer heard"
    PauseWhy.SILENT -> "The car went quiet"
    PauseWhy.BOARD_FAULT -> "The board could not send"
    PauseWhy.UNPLUGGED -> "The adapter came out"
    PauseWhy.STORAGE -> "The phone could not save the scan"
    PauseWhy.USER, PauseWhy.BOARD_CANNOT_ASK, null -> "Continue picks up at question ${number(nextQuestion)}"
}

/** A paused scan that cannot go on yet: what would let it. */
private fun continueHint(why: ScanRefusal) = when (why) {
    ScanRefusal.NO_BOARD -> "Plug in the adapter to continue"
    ScanRefusal.MOVING, ScanRefusal.NOT_PARKED -> "Park the car to continue"
    ScanRefusal.BOARD_TOO_OLD -> "Update the board to V${BoardSession.ASKING_VERSION} to continue"
    else -> refusalWords(why)
}

private fun failedHint(why: CheckFail?) = when (why) {
    CheckFail.NO_REPLY -> "The engine did not answer; nothing more is asked"
    CheckFail.BUS_DISTURBED -> "The car's messages slowed while it was asked"
    CheckFail.BOARD_FAULT -> "The board could not send; nothing more is asked"
    null -> ""
}

/** What stops a scan, in its own words: the bold line of [refused], and a paused scan's hint when nothing better says what would let it. */
private fun refusalWords(why: ScanRefusal) = when (why) {
    ScanRefusal.NO_BOARD -> "No board"
    ScanRefusal.BOARD_TOO_OLD -> "Board too old to ask"
    ScanRefusal.NOWHERE_TO_KEEP -> "Nowhere to keep scans"
    ScanRefusal.CAR_SILENT -> "The car is silent"
    ScanRefusal.LISTENING -> "Listening to the car…"
    ScanRefusal.READING_SPEED -> "Reading the car's speed…"
    ScanRefusal.MOVING -> "Stop the car first"
    ScanRefusal.NOT_PARKED -> PARK_FIRST
}

/** A scan that cannot start: what stops it, what would let it, and what the Asked part says meanwhile. */
private fun refused(why: ScanRefusal, wanted: Boolean): ScanText = when (why) {
    ScanRefusal.NO_BOARD -> ScanText("Not connected", "Plug in the adapter to scan")
    ScanRefusal.BOARD_TOO_OLD -> ScanText(refusalWords(why), "Update the board to V${BoardSession.ASKING_VERSION} to scan", reason = "This board only listens")
    ScanRefusal.LISTENING, ScanRefusal.READING_SPEED ->
        ScanText(refusalWords(why), if (wanted) "The scan starts once the car is known" else "Tap Scan again to scan it", reason = NOTHING_YET)
    ScanRefusal.MOVING -> ScanText(PARK_FIRST, "Stop the car, then tap Scan again", reason = "Nothing is asked while the car moves")
    ScanRefusal.CAR_SILENT -> ScanText(refusalWords(why), "Tap Scan again once the car talks", reason = NOTHING_YET)
    ScanRefusal.NOWHERE_TO_KEEP -> ScanText(refusalWords(why), "The phone's storage could not be opened")
    ScanRefusal.NOT_PARKED -> ScanText(PARK_FIRST, "The scan goes no further without a yes", reason = NOTHING_YET)
}

private const val NOTHING_YET = "Nothing asked yet"

private fun count(n: Int, what: String) = "${number(n)} $what${if (n == 1) "" else "s"}"

/** Grouped as the page does (en-IN): 66,736 and 1,31,072. */
internal fun number(n: Int): String {
    val digits = kotlin.math.abs(n.toLong()).toString()
    if (digits.length <= 3) return if (n < 0) "-$digits" else digits
    val head = digits.dropLast(3)
    val pairs = head.reversed().chunked(2).joinToString(",").reversed()
    return (if (n < 0) "-" else "") + pairs + "," + digits.takeLast(3)
}

/** The word in place of an earlier scan's Share, or of a drive's length ([idle]) while it is being packed. */
internal fun shareWord(id: String, sharing: Sharing, idle: String = "Share"): String = when (id) {
    sharing.packing -> "Packing…"
    sharing.inUse -> "Scan in use"
    sharing.failed -> "No room to pack it"
    else -> idle
}

/** "21 Dec, 18:40", the bold line of an earlier scan. */
internal fun scanTitle(info: ScanInfo, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(info.startedAtMs).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH))

/** "engine off · 1 module · 52 answers", the grey line under it; [answers] is null until counted. */
internal fun scanLine(info: ScanInfo, answers: Int?): String = buildList {
    add(if (info.engine == ScanEngine.OFF) "engine off" else "engine running")
    if (info.firstCheck is FirstCheck.Failed) { add("first check failed"); return@buildList }
    if (info.status != ScanStatus.Done) add("paused")
    add(count(info.modules.size, "module"))
    if (answers != null) add(count(answers, "answer"))
}.joinToString(" · ")
