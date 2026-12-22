package dev.cardiag.ui

import dev.cardiag.coach.CoachState
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.RUNNING_RPM
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.words.Hearing
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** What the big button does. */
enum class MainAction { SAMPLE, ALLOW, WAIT, RECORD, MARK, END_DRIVE }

/** The square beside the status. */
internal enum class StatusMark { EMPTY, FULL, RED }

/** The numbers and the sentence below the engine. */
internal data class Readout(
    /** In full colour; otherwise grey and dull. */
    val awake: Boolean,
    val numbers: List<Pair<String, String>>,
    val sentence: String,
    /** What to do about it, if anything. */
    val detail: String = "",
)

/** Every word on the live screen at one moment. */
internal data class LiveText(
    /** Whether there is a car, and whether it is being recorded: "Connected", "Recording 00:42", "Saved, 00:42", …; of the sample only the last two. */
    val status: String,
    /** Red while recording, as the [status] then is. */
    val mark: StatusMark,
    /** Showing the sample drive, not the car. */
    val sample: Boolean,
    val readout: Readout,
    val button: String,
    val action: MainAction,
    /** The engine-off line: the last lesson's review, or else the last drive's summary, in one line; it opens it. Null when there is neither. */
    val driveDone: String? = null,
)

/**
 * Recording changes the status and the buttons, and nothing else (D31). [heat] is how red the engine
 * looks, so that the words say what the eye sees. For a while after the [coach] speaks, its words
 * stand in the instruction's place, led by the lesson's name while one is practised; [nowMs] is on the same clock as [CoachState.lastSaid].
 */
internal fun liveText(state: RecorderState, s: LiveSnapshot, heat: Float, nowMs: Long, coach: CoachState, locale: Locale = Locale.getDefault()): LiveText {
    val number = NumberFormat.getIntegerInstance(locale)
    val awake = state.connected
    val (sentence, instruction) = words(state, s, heat)
    val said = coach.lastSaid?.takeIf { (_, atMs) -> nowMs - atMs in 0 until COACH_WORDS_MS }
    val detail = said?.let { "${coach.lesson?.takeIf { coach.practising } ?: "Coach"}: “${it.first}”" } ?: instruction
    val action = when {
        // before all else: the adapter is there, and only this stands in the way
        state.link == Link.NEEDS_PERMISSION -> MainAction.ALLOW
        state.paused -> MainAction.END_DRIVE
        state.recording -> MainAction.MARK
        awake -> MainAction.RECORD
        state.link == Link.CONNECTING -> MainAction.WAIT
        else -> MainAction.SAMPLE
    }
    return LiveText(
        status = status(state, awake, nowMs),
        mark = when { state.recording && !state.paused -> StatusMark.RED; awake -> StatusMark.FULL; else -> StatusMark.EMPTY },
        sample = state.demo,
        readout = Readout(awake, numbers(awake, s, number), sentence, detail),
        button = when (action) {
            MainAction.SAMPLE -> "Watch a sample drive"
            MainAction.ALLOW -> "Ask Android"
            MainAction.WAIT -> "One moment"
            MainAction.RECORD -> "Record"
            MainAction.MARK -> "Mark moment"
            MainAction.END_DRIVE -> "End the drive now"
        },
        action = action,
        // only when nothing more must be said: the adapter heard, no fault, the engine off (a running drive has no
        // summary) and nothing recording, so that no problem ("The cable came out.", "Allow Cardiag…") is ever hidden
        driveDone = doneLine(coach.review, coach.summary)?.takeIf { quiet(state) && (s.engine ?: 0f) <= RUNNING_RPM },
    )
}

/** The adapter is there and heard, with nothing wrong, nothing recording and no sample: the engine-off line may speak. */
private fun quiet(state: RecorderState) =
    state.connected && !state.recording && !state.demo && !state.storageFailed && !state.appFault && !state.storageLow

/** How long the coach's words stay on the screen after it speaks. */
private const val COACH_WORDS_MS = 15_000L

/** What is shown of a past drive at one moment. [waiting] means that moment is still being read. */
internal fun replayReadout(s: LiveSnapshot, heat: Float, waiting: Boolean, locale: Locale = Locale.getDefault()) = Readout(
    awake = true,
    numbers = numbers(true, s, NumberFormat.getIntegerInstance(locale)),
    sentence = doing(s, heat) ?: when { s.unreadable -> NEW_CAR; waiting -> "One moment."; else -> "Nothing was recorded here." },
    detail = if (s.unreadable) NOT_READ else "",
)

private const val NEW_CAR = "This car is new to Cardiag."
private const val NOT_READ = "Its messages can be recorded, but not read yet."

/** Messages come, but from a car that is not the one the app can read. */
private val LiveSnapshot.unreadable get() = known == false && framesPerSecond > 0

/** What a past drive says about the one being recorded meanwhile, which goes on unseen. */
internal fun recordingElsewhere(state: RecorderState, nowMs: Long) = if (state.paused) PAUSED else if (state.recording) recording(state, nowMs) else ""

/** What has been kept of this drive's moments, and whether the driver is being listened to. */
internal data class Kept(val marks: Int, val words: Int, val wordsLost: Int, val hearing: Hearing)

/** What the button says for a moment, once what was asked is really done; null if nothing new was. */
internal fun notice(before: Kept, after: Kept): String? = when {
    after.words > before.words -> "Words saved"
    after.wordsLost > before.wordsLost -> "Words not saved"
    after.hearing.endedWith(Hearing.Problem.NOTHING_HEARD, before.hearing) -> "Nothing heard"
    after.hearing.endedWith(Hearing.Problem.NO_MICROPHONE, before.hearing) -> "Microphone is off"
    after.marks > before.marks -> "Moment saved"
    else -> null
}

/** The big button's words at one moment, and under "Mark moment" a smaller [hint] that a hold says what happened. */
internal data class ButtonWords(val label: String, val hint: String? = null)

/** "Listening…" while the driver is heard, else what was just done ([told]), else the [button] of [LiveText]; [marking] while recording. */
internal fun buttonWords(button: String, marking: Boolean, listening: Boolean, told: String?) = when {
    listening -> ButtonWords("Listening…")
    told != null -> ButtonWords(told)
    else -> ButtonWords(button, HOLD_HINT.takeIf { marking })
}

private const val HOLD_HINT = "Hold to say what happened"

private fun Hearing.endedWith(what: Hearing.Problem, before: Hearing) = endings > before.endings && problem == what

private fun recording(state: RecorderState, nowMs: Long): String {
    val saved = state.savedMs
    return when {
        state.recording -> "Recording ${clock(nowMs - state.sinceMs)}"
        saved != null -> "Saved, ${clock(saved)}"
        else -> ""
    }
}

private const val PAUSED = "Recording paused"

/** A listen-only adapter cannot ask the car its name, so the app never says one (D41). */
private fun status(state: RecorderState, awake: Boolean, nowMs: Long) = when {
    state.paused -> "$PAUSED, ${clock(nowMs - state.sinceMs)}"
    state.recording || state.savedMs != null -> recording(state, nowMs)
    state.demo -> "" // the way back says it is the sample
    awake -> "Connected"
    state.link == Link.CONNECTING -> "Connecting"
    else -> "Not connected"
}

private fun numbers(awake: Boolean, s: LiveSnapshot, number: NumberFormat): List<Pair<String, String>> = when {
    awake && s.unreadable -> listOf(
        number.format(s.framesPerSecond) to "messages/s",
        "${s.types}" to "types",
        number.format(s.errors) to if (s.errors == 1) "error" else "errors",
    )
    else -> listOf(
        rpmText(s.engine?.takeIf { awake }, number) to "rpm",
        (s.speed?.takeIf { awake }?.let { "${it.roundToInt()}" } ?: "–") to "km/h",
        (s.coolant?.takeIf { awake }?.let { "${it.roundToInt()}" } ?: "–") to "°C coolant",
    )
}

/** Engine speed to the nearest ten, as on every screen; a dash when it is not known. */
private fun rpmText(rpm: Float?, number: NumberFormat) = rpm?.let { number.format((it / 10).roundToInt() * 10) } ?: "–"

/** The two numbers along the top of the small window: rpm and effort, as number and unit. Dashes without the car. */
internal fun pipReadout(s: LiveSnapshot, connected: Boolean, number: NumberFormat): List<Pair<String, String>> = listOf(
    rpmText(s.engine?.takeIf { connected }, number) to "rpm",
    (s.effort?.takeIf { connected }?.let { "${(it * 100).roundToInt()}" } ?: "–") to "% effort",
)

private fun words(state: RecorderState, s: LiveSnapshot, heat: Float): Pair<String, String> =
    when {
        state.link == Link.NEEDS_PERMISSION -> "Allow Cardiag to use the adapter." to "Tick “always” and Android asks only once."
        state.paused -> "The cable came out." to "Plug it back in within a minute to carry on."
        state.storageFailed -> "The drive could not be saved." to "Check the space on this phone, then record again."
        state.appFault -> "The drive stopped because of a fault in the app." to "What came before it is saved. Record again to go on."
        state.storageLow -> "Less than 500 MB left." to "Marks are still saved, but no messages."
        else -> when (state.link) {
            Link.NONE, Link.NEEDS_PERMISSION -> "Plug in the adapter to wake the engine." to "Then switch on the ignition."
            Link.CONNECTING -> "Meeting the adapter." to "This takes a moment."
            Link.NOT_OUR_BOARD -> "This isn’t a Cardiag adapter." to "The app has left it alone."
            Link.TOO_OLD -> "This adapter needs newer software." to "Update it, then plug it in again."
            Link.SILENT -> "The car has gone quiet." to "This is normal when the ignition is off."
            Link.LISTENING -> if (s.unreadable) NEW_CAR to NOT_READ else (doing(s, heat) ?: "Hearing your car.") to ""
        }
    }

/** What the engine is doing, or null if its speed is not known. */
private fun doing(s: LiveSnapshot, heat: Float): String? {
    val rpm = s.engine ?: return null
    return when {
        rpm <= RUNNING_RPM -> "The ignition is on and the engine is off."
        (s.speed ?: 1f) < 1 -> "Idling, steady."
        heat > .6f -> "Working hard."
        heat > .25f -> "Pulling."
        else -> "Cruising."
    }
}

/** 00:42, or 1:02:05 from an hour on. */
internal fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s < 3600) "%02d:%02d".format(Locale.ROOT, s / 60, s % 60) else "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
}
