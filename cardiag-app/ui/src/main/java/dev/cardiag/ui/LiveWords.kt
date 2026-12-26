package dev.cardiag.ui

import dev.cardiag.check.CheckState
import dev.cardiag.check.EngineCheck
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.LessonBook
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState

/** What a tap on the live screen's sentence does, as TalkBack says it. */
internal enum class Tap(val label: String) { ALLOW("ask Android"), DRIVE_DONE("see how it went"), SCAN("open the scans") }

/**
 * What a screen says (D71): a [title], what to do where there is something to do, and [under] it why, or where things
 * stand. A title that [arrives] comes word by word and dims the engine for a moment; [key] tells the same words said
 * again apart. One that [rests] stands there while there is nothing to say, and comes quietly. TalkBack reads out what is [announced]: not what the coach says aloud, nor what
 * changes all the time.
 */
internal data class LiveWords(
    val title: String, val under: String, val tap: Tap? = null, val arrives: Boolean = false, val key: Long = 0, val announced: Boolean = true, val rests: Boolean = false,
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
    /** What it works on: "Working on 2 skills". */
    val working: String,
    val check: CheckState,
    /** The drive saved last, until another begins; and since when the car says nothing. */
    val ended: LiveModel.Ended?,
    val quietSinceMs: Long?,
    /** Since when storage or the app itself is in trouble. */
    val troubleSinceMs: Long?,
    val nowMs: Long,
    /** How red the engine looks, so that the words say what the eye sees. */
    val heat: Float,
    /** When the driver last pressed the coach's button, and Auto-record. */
    val coachSetMs: Long? = null,
    val autoSetMs: Long? = null,
    /** No drive has recorded itself yet, so it is told beforehand that one will. */
    val untold: Boolean = false,
    /** When a check was made: "just now", "6:02 pm". */
    val checkedWhen: (EngineCheck) -> String,
)

/**
 * What the live screen says, the most pressing first (D64): the coach's words or what failed, an example's own words,
 * what a press of the coach's button did, the coach's promise, what is
 * being recorded or is not, a drive just saved, the engine check, and then a quiet word about where things stand. What
 * was said goes away again (D71).
 */
internal fun liveWords(f: LiveFacts): LiveWords =
    pressing(f.recorder, f.coach, f.ended, f.troubleSinceMs, f.nowMs, f.coachSetMs)
        ?: example(f)
        ?: coachSet(f)
        ?: quiet(f)
        ?: recording(f)
        ?: saved(f)
        ?: (if (middle(f.recorder, f.car) == Middle.HOME) homeWords(f) else beside(f))

/**
 * What failed, or the coach's last words. Only the adapter keeps the coach from being shown for as long as it is in
 * the way: other [trouble] is told first, for a while, and then gives way to what the coach says after it began. It
 * comes back when that is gone.
 */
private fun pressing(r: RecorderState, coach: CoachState, ended: LiveModel.Ended?, troubleSinceMs: Long?, nowMs: Long, coachSetMs: Long?): LiveWords? {
    val failed = failure(r)
    val line = if (r.demo) null else lastLine(coach, ended, nowMs)?.takeIf { it.key >= (coachSetMs ?: 0) }
    if (failed == null || line == null) return failed ?: line
    val since = troubleSinceMs ?: nowMs
    return if (trouble(r) == failed && nowMs - since >= TROUBLE_FIRST_MS && line.key > since) line else failed
}

/** What stops the app from doing its work, and what to do about it; null when nothing does. */
internal fun failure(r: RecorderState): LiveWords? = when {
    // before all else: the adapter is there, and only this stands in the way
    r.link == Link.NEEDS_PERMISSION -> failed("Allow the adapter.", "Tick “always” and it asks only once", Tap.ALLOW)
    r.paused -> failed("Plug it back in.", "The cable came out")
    else -> trouble(r) ?: when (r.link) {
        Link.NOT_OUR_BOARD -> failed("Not our adapter.", "The app has left it alone")
        Link.TOO_OLD -> failed("Update the adapter.", "Its software is too old")
        else -> null
    }
}

/** What is wrong with storage or the app itself, while the car may be driving on. */
internal fun trouble(r: RecorderState): LiveWords? = when {
    r.storageFailed -> failed("Free some space.", "This drive couldn’t be saved")
    r.appFault -> failed("Press Record again.", "A fault in the app stopped it")
    r.storageLow -> failed("Free some space.", "Nearly full. Only marks are kept")
    else -> null
}

private fun failed(title: String, under: String, tap: Tap? = null) = LiveWords(title, under, tap, arrives = true)

internal const val DRIVE = "This drive"
private const val CAR = "Your car"

/** A lesson's example is not the car: it says only what its engine does. */
private fun example(f: LiveFacts) = if (f.recorder.demo) LiveWords(doing(f.car, f.heat) ?: HEARING, "Example", announced = false) else null

/**
 * The last thing the coach said on the drive under way: while it says it, and [STAYS_MS] more (D71). What it said before
 * the recording was stopped gives way to that. A screen reader leaves it to the coach's own voice.
 */
internal fun lastLine(coach: CoachState, ended: LiveModel.Ended?, nowMs: Long): LiveWords? {
    val said = coach.lastSaid?.takeIf { coach.talks && coach.driving } ?: return null
    if (ended != null && said.atMs < ended.atMs) return null
    // a voice that never says it is done does not keep its words standing
    if (nowMs - (said.overMs ?: (said.atMs + LONGEST_MS)) >= STAYS_MS) return null
    return LiveWords(said.remark.act, said.remark.why, arrives = true, key = said.atMs, announced = false)
}

/** Whenever it says nothing (D77): it speaks by itself, and hears nobody. */
private const val WILL_SPEAK = "Just drive."

/** With every lesson off it has nothing to talk about. */
private const val NO_LESSONS = "No lesson is on, so I’ll be quiet"

/** What it will do on the drive that begins. */
private fun promise(coach: CoachState) = if (coach.talks && coach.focus.isEmpty()) NO_LESSONS else when (coach.mode) {
    CoachMode.FEEDBACK -> "I’ll talk you through it"
    CoachMode.POLISH -> "I’ll speak up if a habit is back"
    CoachMode.PASSIVE -> "I’ll take notes"
}

/** The mode's name, on the button and on the coach's page. */
internal val CoachMode.title get() = when (this) { CoachMode.FEEDBACK -> "Feedback"; CoachMode.POLISH -> "Polish"; CoachMode.PASSIVE -> "Passive" }

/** What a press of the coach's button made of it, live and in a past drive alike. */
internal fun coachIs(coach: CoachState, atMs: Long) = if (coach.talks && coach.focus.isEmpty()) LiveWords("${coach.mode.title}.", NO_LESSONS, arrives = true, key = atMs) else when (coach.mode) {
    CoachMode.FEEDBACK -> "I’ll talk you through the drive"
    CoachMode.POLISH -> "Only when a mistake comes back"
    CoachMode.PASSIVE -> "I’ll take notes and say nothing"
}.let { LiveWords("${coach.mode.title}.", it, arrives = true, key = atMs) }

/** What the driver has just made of the coach, unless they pressed Auto-record after it. */
private fun coachSet(f: LiveFacts): LiveWords? {
    val set = f.coachSetMs?.takeIf { f.nowMs - it < SHOWN_MS && it >= (f.autoSetMs ?: 0) } ?: return null
    return coachIs(f.coach, set)
}

/** What the coach is doing, as every caption says it: taking notes, or working on some of the [lessons]. */
internal fun working(coach: CoachState, lessons: LessonBook, past: Boolean = false): String {
    val on = lessons.lessons.filter { it.id in coach.focus }
    return when {
        !coach.talks -> if (past) "From my notes" else "Taking notes"
        on.isEmpty() || on.size == lessons.lessons.size -> DRIVE
        on.size == 1 -> "Working on ${on.single().title.lowercase()}"
        else -> "Working on ${on.size} skills"
    }
}

/**
 * While recording a car the coach knows: that it began by itself, and what the coach will do, each for a
 * moment. After that a plain line stands there, over what the coach works on (D77).
 */
private fun quiet(f: LiveFacts): LiveWords? {
    val r = f.recorder
    if (!r.recording || f.coach.known != true) return null
    if (r.byItself && f.nowMs - r.sinceMs < SHOWN_MS) return LiveWords("Recording this drive.", "It started by itself", arrives = true, key = r.sinceMs)
    val told = r.sinceMs + if (r.byItself) SHOWN_MS else 0
    return if (f.nowMs - told < SHOWN_MS) LiveWords(WILL_SPEAK, promise(f.coach), arrives = true, key = told) else LiveWords(WILL_SPEAK, f.working, announced = false, rests = true)
}

/** What becomes of the drives to come, once Auto-record was pressed, and of this one when nothing keeps it (D71). */
private fun recording(f: LiveFacts): LiveWords? {
    val r = f.recorder
    if (r.recording) return null
    val set = f.autoSetMs
    val unkept = r.unrecordedSinceMs
    return when {
        set != null && f.nowMs - set < SHOWN_MS -> if (r.awaitsDrive) READY.copy(arrives = true, key = set) else if (r.auto) LiveWords("Auto-record is on.", "Drives record themselves", arrives = true, key = set) else LiveWords("Auto-record is off.", "Press Record to keep a drive", arrives = true, key = set)
        unkept != null && f.nowMs - unkept < UNKEPT_MS -> LiveWords("Press Record.", "This drive isn’t being recorded", arrives = true, key = unkept)
        else -> null
    }
}

private val READY = LiveWords("Ready to record.", "It starts when you drive off")

/** A drive just saved, which can be looked at until the next one; engine problems come before it after a moment. */
private fun saved(f: LiveFacts): LiveWords? {
    val ended = f.ended?.takeIf { !f.recorder.recording } ?: return null
    if (f.nowMs - ended.atMs >= SAVED_MS && found(f.check)) return null
    val length = clock(ended.lengthMs)
    return if (ended.drive == null) LiveWords("Drive saved.", length) else LiveWords("Drive saved.", if (f.coach.talks) "$length. Tap to see how it went" else "Tap to see my notes", Tap.DRIVE_DONE)
}

/** What the car plugged in is known to be, once nothing more pressing is to be said. */
private fun beside(f: LiveFacts): LiveWords {
    val r = f.recorder
    val rpm = f.car.engine
    val check = checkWords(f)
    return when {
        check != null && found(f.check) -> check
        r.link == Link.SILENT && f.quietSinceMs != null && f.nowMs - f.quietSinceMs >= QUIET_AFTER_MS ->
            LiveWords("The car is quiet.", "Normal with the ignition off")
        f.car.known == false -> LiveWords("New to Halfclutch.", "I can record it, but not read it yet")
        f.untold && r.awaitsDrive && f.car.known == true -> READY
        check != null -> check
        f.car.known == null || r.link == Link.SILENT -> LiveWords(HEARING, CAR)
        rpm != null && rpm <= RUNNING_RPM -> LiveWords(ENGINE_OFF, "The ignition is on")
        r.recording -> LiveWords("Recording this drive.", CAR)
        else -> if (r.awaitsDrive) READY else LiveWords("Ready when you are.", CAR)
    }
}

/** The check found something, sure or not, or the car's own light is on. */
private fun found(check: CheckState) = check is CheckState.Done && (check.check.problems.isNotEmpty() || check.check.light == true)

/** The engine check of the car plugged in, never more than was checked (D63, D64); null while nothing was asked. */
private fun checkWords(f: LiveFacts): LiveWords? = when (val check = f.check) {
    CheckState.Waiting -> null
    CheckState.Checking -> LiveWords("Checking your engine.", "This takes a moment")
    CheckState.NoAnswer -> LiveWords("Engine not checked.", "It gave no answer", Tap.SCAN)
    is CheckState.Done -> LiveWords("${checkResult(check.check)}.", if (partly(check.check)) "Engine partly checked" else "Engine checked ${f.checkedWhen(check.check)}", Tap.SCAN)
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

/** Away from the car: what the app is for. */
private fun homeWords(f: LiveFacts): LiveWords = when {
    f.recorder.link == Link.CONNECTING -> LiveWords("Meeting the adapter.", "This takes a moment")
    else -> LiveWords("Drive it better.", "See what your car says")
}

/** The small window's words: what failed, or what the coach just said to do; none otherwise. */
internal fun pipWords(r: RecorderState, coach: CoachState, ended: LiveModel.Ended?, troubleSinceMs: Long?, nowMs: Long, coachSetMs: Long?): String =
    pressing(r, coach, ended, troubleSinceMs, nowMs, coachSetMs)?.title.orEmpty()

/** Trouble is told this long before the coach may speak over it. */
private const val TROUBLE_FIRST_MS = 8_000L
/** What was said stays this long once it has been said, and the longest that saying it can take. */
internal const val STAYS_MS = 4_000L
private const val LONGEST_MS = 12_000L
/** How long words stand that nobody says, and those about a drive that nothing keeps. */
internal const val SHOWN_MS = 5_000L
private const val UNKEPT_MS = 8_000L
/** A drive just saved gives way to engine problems after this, and a silent car is called quiet. */
private const val SAVED_MS = 4_000L
private const val QUIET_AFTER_MS = 2_000L
