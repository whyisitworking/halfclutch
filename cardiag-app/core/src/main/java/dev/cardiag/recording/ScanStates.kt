package dev.cardiag.recording

import dev.cardiag.asking.ScanProgress
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What happened to a scan, as [ScanRun] (any thread, and the reader) and the [ScanClerk] tell it. */
internal sealed interface ScanEvent {
    /** Scan was pressed and taken; [continuing] a stopped scan keeps what it showed, a new one shows nothing of the last. */
    data class Pressed(val engine: ScanEngine, val longSweep: Boolean, val continuing: Boolean) : ScanEvent
    /** A scan may not be started now ([ScanRun]'s refusal): the press was refused, and so would the next be. */
    data class Refused(val why: ScanRefusal) : ScanEvent
    /** The press's own answers refuse it (not parked; the long sweep with the engine off). */
    data class Declined(val why: ScanRefusal) : ScanEvent
    /** A car the app does not know: "parked?" and "engine running?" first. */
    data object NeedsAnswers : ScanEvent
    /** The clerk found the scan to continue is not of this car. */
    data object OtherCar : ScanEvent
    /** The clerk stopped the scan before or while it ran (being shared, no board to run it, storage). */
    data class ClerkPaused(val why: PauseWhy) : ScanEvent
    /** The reader began asking for the scan [id]; [verifying] the car's VIN first. */
    data class Began(val engine: ScanEngine, val firstCheck: FirstCheck?, val id: String, val verifying: Boolean) : ScanEvent
    /** The car gave the scan's VIN again. */
    data object Verified : ScanEvent
    data object FirstCheckPassed : ScanEvent
    data class Progress(val asked: Int, val total: Int, val modules: Int, val answers: Int, val progress: ScanProgress, val secondsLeft: Int?) : ScanEvent
    /** The reader paused the scan; [id] when known. */
    data class Paused(val why: PauseWhy, val id: String?, val progress: ScanProgress) : ScanEvent
    /** The scan is over: done, or [failed] its first check. */
    data class Done(val asked: Int, val modules: Int, val answers: Int, val failed: FirstCheck.Failed?, val progress: ScanProgress) : ScanEvent
    /** A scan already paused learns its real reason ([ScanRun.detached]). */
    data class Repaused(val why: PauseWhy) : ScanEvent
    /** The clerk opened the scan [id]'s files for writing. */
    data class Opened(val id: String) : ScanEvent
    /** The clerk closed them. */
    data object Closed : ScanEvent
    /**
     * Checked while no scan runs: [why] a scan may not start (null: it may), [parkRefused] a "no" to "parked?" is shown,
     * [unknownCar] a car the app does not know is heard, [engine] the known car's engine.
     */
    data class Availability(val why: ScanRefusal?, val parkRefused: Boolean, val unknownCar: Boolean, val engine: ScanEngine?) : ScanEvent
    /** The board is gone. */
    data object Detached : ScanEvent
}

/** The state after [event]: every change to a [ScanState] is made here. copy() keeps every field as it was unless named. */
internal fun ScanState.after(event: ScanEvent): ScanState = when (event) {
    is ScanEvent.Pressed -> {
        // The progress shown, and [ScanState.open] (a scan just paused may still be closing), stay until the clerk has
        // the scan ready, so a refused Continue still says where it was. What the press settled goes: the questions
        // asked first of a car the app does not know, and a refusal.
        val keep = event.continuing
        copy(
            running = true, engine = event.engine, canStart = false, why = null, needsAnswers = false, longSweep = event.longSweep,
            secondsLeft = null,
            // a new scan shows nothing of the last one
            id = if (keep) id else null, progress = if (keep) progress else null, firstCheck = if (keep) firstCheck else null,
            asked = if (keep) asked else 0, answers = if (keep) answers else 0, modules = if (keep) modules else 0,
        )
    }
    is ScanEvent.Refused -> copy(canStart = false, why = event.why)
    is ScanEvent.Declined -> copy(why = event.why)
    ScanEvent.NeedsAnswers -> copy(needsAnswers = true)
    ScanEvent.OtherCar -> copy(running = false, why = ScanRefusal.OTHER_CAR)
    is ScanEvent.ClerkPaused -> copy(running = false, status = ScanStatus.Paused(event.why))
    is ScanEvent.Began -> copy(
        running = true, status = ScanStatus.Running, firstCheck = event.firstCheck, engine = event.engine, why = null,
        canStart = false, id = event.id, verifying = event.verifying,
    )
    ScanEvent.Verified -> copy(verifying = false)
    ScanEvent.FirstCheckPassed -> copy(firstCheck = FirstCheck.Passed)
    is ScanEvent.Progress -> copy(
        asked = event.asked, total = event.total, modules = event.modules, answers = event.answers,
        progress = event.progress, secondsLeft = event.secondsLeft,
    )
    is ScanEvent.Paused -> copy(
        running = false, status = ScanStatus.Paused(event.why), verifying = false, secondsLeft = null, id = event.id ?: id,
        progress = event.progress,
    )
    is ScanEvent.Done -> copy(
        running = false, status = ScanStatus.Done, asked = event.asked, total = event.asked, modules = event.modules,
        answers = event.answers, firstCheck = event.failed ?: firstCheck, progress = event.progress, verifying = false, secondsLeft = null,
    )
    is ScanEvent.Repaused -> copy(status = ScanStatus.Paused(event.why))
    is ScanEvent.Opened -> copy(open = event.id)
    ScanEvent.Closed -> copy(open = null)
    is ScanEvent.Availability -> if (running) this else copy(
        canStart = event.why == null,
        why = event.why ?: if (event.parkRefused) ScanRefusal.NOT_PARKED else why?.takeIf { it == ScanRefusal.ENGINE_OFF || it == ScanRefusal.OTHER_CAR },
        needsAnswers = event.why == null && event.unknownCar,
        engine = event.engine ?: if (event.unknownCar) null else engine,
    )
    ScanEvent.Detached -> copy(canStart = false, why = ScanRefusal.NO_BOARD, needsAnswers = false)
}

/** The one writer of the scan's [ScanState]: every thread sends events here, and [after] makes each change. */
internal class ScanStates(initial: ScanState = ScanState(why = ScanRefusal.NO_BOARD)) {
    private val state = MutableStateFlow(initial)
    val flow: StateFlow<ScanState> = state.asStateFlow()
    val value: ScanState get() = state.value

    fun send(event: ScanEvent) = state.update { it.after(event) }
}
