package dev.cardiag.ui

import dev.cardiag.recording.ScanState
import dev.cardiag.scan.ScanInfo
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
 * A press of Scan, Continue or Scan again, kept until the car allows a scan (D49, ruling W). Only the short wait to
 * know the car keeps it; anything that needs the user (stop the car, plug in, park) drops it, and then nothing is sent
 * without another tap. A scan paused or done in this run of the app is shown as it is: opening the screen sends nothing.
 */
internal object ScanWish {
    /** Opening the Scan screen is a press of Scan only when this run of the app has no scan to show. */
    fun onOpen(s: ScanState): Boolean = s.status == null && !s.running

    /** What a wish becomes in state [s]: whether it is still [Step.wanted], and whether to [Step.start] the scan now. */
    fun step(s: ScanState, wanted: Boolean): Step = when {
        s.running || !wanted -> Step(wanted = false, start = false)
        s.canStart && !s.needsAnswers -> Step(wanted = false, start = true)
        // another car: its two questions stand until it is started or refused
        s.canStart -> Step(wanted = true, start = false)
        s.why == null || s.why in KEEPS -> Step(wanted = true, start = false)
        else -> Step(wanted = false, start = false)
    }

    data class Step(val wanted: Boolean, val start: Boolean)

    private val KEEPS = setOf("Listening to the car…", "Reading the car's speed…")
}

/**
 * [wanted]: a scan was asked for and has not started ([ScanWish]); for a car the app does not know, its questions are
 * shown when [ScanState.needsAnswers]. [parked] and [engineRunning] are their answers so far.
 */
internal fun scanText(s: ScanState, wanted: Boolean, parked: Boolean?, engineRunning: Boolean?): ScanText {
    if (!s.running && s.needsAnswers && wanted) {
        val notParked = parked == false || s.why == PARK_FIRST
        return ScanText(
            if (notParked) PARK_FIRST else "New car · nothing sent yet",
            if (notParked) "The scan goes no further without a yes" else "Two questions first",
            questions = true, startable = parked == true && engineRunning != null,
        )
    }
    if (s.running) return ScanText("${engineWords(s.engine)} · ${part(s)}", s.next ?: runningHint(s), ScanAction.PAUSE)
    val status = s.status
    val again = ScanAction.AGAIN.takeIf { s.canStart }
    if (status == "done") {
        val failed = s.firstCheck?.takeIf { it.startsWith("failed") }
        if (failed != null) return ScanText("Scan stopped · first check failed", failedHint(failed.substringAfter(": ")), again)
        return ScanText("Scan done · ${count(s.modules, "module")} · ${count(s.answers, "answer")}", s.next.orEmpty(), again)
    }
    if (status != null && status.startsWith("paused")) {
        // the sweep counts its own questions, so its next one is counted the same way
        val next = if (s.phase == "sweep") s.part + 1 else s.asked + 1
        val hint = s.why?.let(::continueHint) ?: pausedHint(status.substringAfter(": "), next)
        return ScanText("Paused · ${part(s)}", hint, ScanAction.CONTINUE.takeIf { s.canStart })
    }
    val why = s.why ?: return ScanText("Ready to scan", "Nothing is sent to the car until you start", ScanAction.AGAIN.takeIf { s.canStart })
    val refusal = refused(why, wanted)
    // a wish dropped: Scan again asks once more, unless no tap could help (no board, or one too old)
    return if (wanted || why in HOPELESS) refusal else refusal.copy(action = ScanAction.AGAIN)
}

private val HOPELESS = setOf("No board", "Board too old to ask", "Nowhere to keep scans")

private const val PARK_FIRST = "Park the car first"

private fun engineWords(engine: String?) = when (engine) {
    "off" -> "Engine off"
    "running" -> "Engine running"
    else -> "Scanning"
}

/** What the scan has got to: the first check, the sweep with its own count, or the modules' questions of all. */
private fun part(s: ScanState) = when (s.phase) {
    "first check" -> "first check"
    "sweep" -> "finding modules · ${number(s.part)} of ${number(s.partTotal)}"
    null -> "starting"
    else -> "${number(s.asked)} of ${number(s.total)} · ${count(s.modules, "module")}"
}

private fun runningHint(s: ScanState) = when (s.phase) {
    "first check" -> "One question to the engine, then a short wait"
    "sweep" -> if (s.found.isEmpty()) "None found yet" else "Found so far: " + s.found.joinToString(", ") { "%03X".format(it) }
    null -> "Nothing is sent before the car is checked"
    else -> timeLeft(s.total - s.asked)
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

private fun pausedHint(why: String, nextQuestion: Int) = when (why) {
    "paused" -> "Continue picks up at question ${number(nextQuestion)}"
    "sharing" -> "It was being shared; Continue once that is done"
    "moving" -> "The car moved"
    "speed unknown" -> "The car's speed was no longer heard"
    "silent" -> "The car went quiet"
    "board fault" -> "The board could not send"
    "unplugged" -> "The adapter came out"
    "storage" -> "The phone could not save the scan"
    else -> "Continue picks up at question ${number(nextQuestion)}"
}

/** A paused scan that cannot go on yet: what would let it. */
private fun continueHint(why: String) = when (why) {
    "No board" -> "Plug in the adapter to continue"
    "Stop the car first" -> "Park the car to continue"
    PARK_FIRST -> "Park the car to continue"
    "Board too old to ask" -> "Update the board to V1012 to continue"
    else -> why
}

private fun failedHint(why: String) = when (why) {
    "no reply" -> "The engine did not answer; nothing more is asked"
    "bus disturbed" -> "The car's messages slowed while it was asked"
    "board fault" -> "The board could not send; nothing more is asked"
    else -> why
}

/** A scan that cannot start: what stops it, what would let it, and what the Asked part says meanwhile. */
private fun refused(why: String, wanted: Boolean): ScanText = when (why) {
    "No board" -> ScanText("Not connected", "Plug in the adapter to scan")
    "Board too old to ask" -> ScanText(why, "Update the board to V1012 to scan", reason = "This board only listens")
    "Listening to the car…", "Reading the car's speed…" ->
        ScanText(why, if (wanted) "The scan starts once the car is known" else "Tap Scan again to scan it", reason = NOTHING_YET)
    "Stop the car first" -> ScanText(PARK_FIRST, "Stop the car, then tap Scan again", reason = "Nothing is asked while the car moves")
    "The car is silent" -> ScanText(why, "Tap Scan again once the car talks", reason = NOTHING_YET)
    "Nowhere to keep scans" -> ScanText(why, "The phone's storage could not be opened")
    PARK_FIRST -> ScanText(why, "The scan goes no further without a yes", reason = NOTHING_YET)
    else -> ScanText(why, "", reason = NOTHING_YET)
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

/** The word in place of an earlier scan's Share. */
internal fun shareWord(id: String, sharing: Sharing): String = when (id) {
    sharing.packing -> "Packing…"
    sharing.inUse -> "Scan in use"
    sharing.failed -> "No room to pack it"
    else -> "Share"
}

/** "21 Dec, 18:40", the bold line of an earlier scan. */
internal fun scanTitle(info: ScanInfo, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(info.startedAtMs).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH))

/** "engine off · 1 module · 52 answers", the grey line under it; [answers] is null until counted. */
internal fun scanLine(info: ScanInfo, answers: Int?): String = buildList {
    add("engine ${info.engine}")
    if (info.firstCheck?.startsWith("failed") == true) { add("first check failed"); return@buildList }
    if (info.status != "done") add("paused")
    add(count(info.modules.size, "module"))
    if (answers != null) add(count(answers, "answer"))
}.joinToString(" · ")
