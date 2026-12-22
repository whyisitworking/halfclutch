package dev.cardiag.ui

import dev.cardiag.check.CheckState
import dev.cardiag.check.EngineCheck
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Level
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState

/** What a tap on the live screen's sentence does, as TalkBack says it. */
internal enum class Tap(val label: String) { ALLOW("ask Android"), DRIVE_DONE("open how it went"), SCAN("open the scans") }

/**
 * What stands at the top of the live screen: a [caption] and one [sentence]. One that [arrives] comes word by word and
 * dims the engine for a moment; [key] tells the same words said again apart. A [soft] one was said a while ago. TalkBack
 * reads out one that is [announced]: not what the coach says aloud, nor what changes all the time.
 */
internal data class LiveWords(
    val caption: String, val sentence: String, val tap: Tap? = null, val arrives: Boolean = false, val soft: Boolean = false, val key: Long = 0, val announced: Boolean = true,
)

/** What stands between the words and the row. */
internal enum class Middle { ENGINE, HOME, NEW_CAR }

/** The engine for a car being read, still there while a drive waits for its cable; a car not plugged in has none (D64). */
internal fun middle(r: RecorderState, s: LiveSnapshot) = when {
    !r.connected && !r.recording -> Middle.HOME
    s.known == false && !r.demo -> Middle.NEW_CAR
    else -> Middle.ENGINE
}

/** All that the sentence is chosen from, at one moment. [nowMs] is on the clock of [CoachState.lastSaid]. */
internal class LiveFacts(
    val recorder: RecorderState,
    val car: LiveSnapshot,
    val coach: CoachState,
    val check: CheckState,
    /** The drive saved last, until another begins; and since when the car says nothing. */
    val ended: LiveModel.Ended?,
    val quietSinceMs: Long?,
    /** Since when storage or the app itself is in trouble. */
    val troubleSinceMs: Long?,
    /** What is shown away from the car; null until it is known. */
    val home: Home?,
    val nowMs: Long,
    /** How red the engine looks, for an example's words. */
    val heat: Float,
    /** When a check was made: "just now", "6:02 pm". */
    val checkedWhen: (EngineCheck) -> String,
)

/**
 * The one sentence of the live screen, the most pressing first (D64): what failed, an example's own words, the coach,
 * a drive just saved, the engine check, and then a quiet word about where things stand.
 */
internal fun liveWords(f: LiveFacts): LiveWords =
    pressing(f.recorder, f.coach, f.ended, f.troubleSinceMs, f.nowMs)
        ?: example(f)
        ?: promise(f.recorder, f.coach)
        ?: saved(f)
        ?: (if (middle(f.recorder, f.car) == Middle.HOME) homeWords(f) else beside(f))

/**
 * What failed, or the coach's last words. Only the adapter keeps the coach from being shown for as long as it is in
 * the way: other [trouble] is told first, for a while, and then gives way to what the coach says after it began. It
 * comes back when that is gone.
 */
private fun pressing(r: RecorderState, coach: CoachState, ended: LiveModel.Ended?, troubleSinceMs: Long?, nowMs: Long): LiveWords? {
    val failed = failure(r)
    val line = if (r.demo) null else lastLine(coach, ended, nowMs)
    if (failed == null || line == null) return failed ?: line
    val since = troubleSinceMs ?: nowMs
    return if (trouble(r) == failed && nowMs - since >= TROUBLE_FIRST_MS && line.key > since) line else failed
}

/** What stops the app from doing its work, and what to do about it; null when nothing does. */
internal fun failure(r: RecorderState): LiveWords? = when {
    // before all else: the adapter is there, and only this stands in the way
    r.link == Link.NEEDS_PERMISSION -> failed(ADAPTER, "Tap to allow the adapter. Tick “always” and Android asks only once.", Tap.ALLOW)
    r.paused -> failed(ADAPTER, "The cable came out. Push it back in within a minute to carry on.")
    else -> trouble(r) ?: when (r.link) {
        Link.NOT_OUR_BOARD -> failed(ADAPTER, "This isn’t a Cardiag adapter. The app has left it alone.")
        Link.TOO_OLD -> failed(ADAPTER, "This adapter needs newer software. Update it, then plug it in again.")
        else -> null
    }
}

/** What is wrong with storage or the app itself, while the car may be driving on. */
internal fun trouble(r: RecorderState): LiveWords? = when {
    r.storageFailed -> failed(DRIVE, "The drive couldn’t be saved. Check the space on this phone, then record again.")
    r.appFault -> failed(DRIVE, "A fault in the app stopped the drive. What came before is saved. Record again.")
    r.storageLow -> failed(DRIVE, "Less than 500 MB left. Marks are still saved, but no messages.")
    else -> null
}

private fun failed(caption: String, sentence: String, tap: Tap? = null) = LiveWords(caption, sentence, tap, arrives = true)

private const val ADAPTER = "Adapter"
private const val DRIVE = "This drive"
private const val CAR = "Your car"

/** A lesson's example is not the car: it says only what its engine does. */
private fun example(f: LiveFacts) = if (f.recorder.demo) LiveWords("Example", doing(f.car, f.heat) ?: HEARING, announced = false) else null

/**
 * The last thing the coach said on the drive under way, softer after a while; what it said before the recording was
 * stopped gives way to that.
 */
internal fun lastLine(coach: CoachState, ended: LiveModel.Ended?, nowMs: Long): LiveWords? {
    val (words, atMs) = coach.lastSaid?.takeIf { coach.driving } ?: return null
    if (ended != null && atMs < ended.atMs) return null
    return LiveWords(coachCaption(coach), words, arrives = true, soft = coach.speaking == null && nowMs - atMs >= SOFT_AFTER_MS, key = atMs, announced = false)
}

/** While recording, until the coach first speaks: that it will. */
private fun promise(r: RecorderState, coach: CoachState): LiveWords? {
    val speaks = coach.known == true && (practised(coach) != null || coach.on && coach.level != Level.SILENT)
    return if (r.recording && speaks) LiveWords(coachCaption(coach), "I’ll speak when the road is calm.") else null
}

/** The lesson this drive practises, or will once the engine turns; one chosen during a drive waits for the next. */
private fun practised(coach: CoachState) = coach.lesson?.takeIf { coach.practising || !coach.driving }

private fun coachCaption(coach: CoachState) = "Coach · ${practised(coach) ?: "Everything"}"

/** A drive just saved, and what the coach made of it once the engine is off, which stays until the next drive. */
private fun saved(f: LiveFacts): LiveWords? {
    if (f.recorder.recording) return null
    val ended = f.ended ?: return null
    val off = f.recorder.connected && (f.car.engine ?: 0f) <= RUNNING_RPM
    val result = if (off && ended.coached) coachResult(f.coach) else null
    val caption = "$DRIVE · ${clock(ended.lengthMs)}"
    return when {
        result != null -> LiveWords(caption, "Saved. $result", Tap.DRIVE_DONE)
        f.nowMs - ended.atMs < SAVED_MS -> LiveWords(caption, "Saved.")
        else -> null
    }
}

private fun coachResult(coach: CoachState) = doneLine(coach.review, coach.summary)?.let(::plainResult)

/** What the car plugged in is known to be, once nothing more pressing is to be said. */
private fun beside(f: LiveFacts): LiveWords {
    val r = f.recorder
    val rpm = f.car.engine
    val check = checkWords(f)
    // kept until the coach's next drive, so it may be days old: anything known of the car now comes before it
    val older = if (f.ended == null && !r.recording) coachResult(f.coach) else null
    return when {
        check != null && found(f.check) -> check
        r.link == Link.SILENT && f.quietSinceMs != null && f.nowMs - f.quietSinceMs >= QUIET_AFTER_MS ->
            LiveWords(CAR, "The car has gone quiet. This is normal when the ignition is off.")
        f.car.known == false -> LiveWords("New car", "I can record this car, but can’t read it yet.")
        check != null -> check
        f.car.known == null || r.link == Link.SILENT -> LiveWords(CAR, HEARING)
        rpm != null && rpm <= RUNNING_RPM -> older?.let { LiveWords("Your last drive with the coach", it, Tap.DRIVE_DONE) } ?: LiveWords(CAR, ENGINE_OFF)
        r.recording -> LiveWords(CAR, "Recording this drive.")
        else -> LiveWords(CAR, "Ready when you are.")
    }
}

/** The check found something, sure or not, or the car's own light is on. */
private fun found(check: CheckState) = check is CheckState.Done && (check.check.problems.isNotEmpty() || check.check.light == true)

/** The engine check of the car plugged in, never more than was checked (D63, D64); null while nothing was asked. */
private fun checkWords(f: LiveFacts): LiveWords? = when (val check = f.check) {
    CheckState.Waiting -> null
    CheckState.Checking -> LiveWords("Engine check", "Checking your engine.")
    CheckState.NoAnswer -> LiveWords("Engine check", "Couldn’t check the engine.", Tap.SCAN)
    is CheckState.Done -> LiveWords(if (partly(check.check)) "Engine partly checked" else "Engine checked ${f.checkedWhen(check.check)}", "${checkResult(check.check)}.", Tap.SCAN)
}

/** There may be more problems than those found. An empty list is the engine's own word that there are none. */
internal fun partly(check: EngineCheck) = check.problems.isNotEmpty() && !check.complete

/** What a check says, without its full stop. A light the car could not explain is never "no problems". */
internal fun checkResult(check: EngineCheck): String {
    fun count(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"
    return when {
        check.stored.isNotEmpty() -> count(check.stored.size, "engine problem")
        check.pending.isNotEmpty() -> count(check.pending.size, "possible engine problem")
        check.light == true -> "The engine’s warning light is on"
        else -> "No engine problems"
    }
}

/** Away from the car: what the app is for, or how the last drive went. */
private fun homeWords(f: LiveFacts): LiveWords = when {
    f.recorder.link == Link.CONNECTING -> LiveWords("Connecting", "Meeting the adapter. This takes a moment.")
    f.home == null -> LiveWords(NOT_PLUGGED_IN, "")
    f.home.last == null -> LiveWords(NOT_PLUGGED_IN, "See what your car says, and drive it better.")
    else -> LiveWords(NOT_PLUGGED_IN, lastDriveWent(f.home.last.past.coach))
}

private const val NOT_PLUGGED_IN = "Not plugged in"

/** The small window's words: what failed, or the coach's last ones; none otherwise. */
internal fun pipWords(r: RecorderState, coach: CoachState, ended: LiveModel.Ended?, troubleSinceMs: Long?, nowMs: Long): String =
    pressing(r, coach, ended, troubleSinceMs, nowMs)?.sentence.orEmpty()

/** Trouble is told this long before the coach may speak over it. */
private const val TROUBLE_FIRST_MS = 8_000L
/** The coach's words soften this long after they came, "Saved." alone goes, and a silent car is called quiet. */
private const val SOFT_AFTER_MS = 4_600L
private const val SAVED_MS = 4_000L
private const val QUIET_AFTER_MS = 2_000L
