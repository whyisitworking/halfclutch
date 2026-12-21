package dev.cardiag.recording

import dev.cardiag.coach.DriveCoach
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** [shape] is null until it has been worked out; [coach] is null when the coach said nothing about the drive. */
class PastDrive(val info: DriveInfo, val shape: DriveShape?, val coach: DriveCoach?)

/** The drives of the past, newest first, kept up to date as drives end and are repaired. */
class DriveLibrary(
    private val store: DriveStore,
    private val shapes: DriveShapes,
    state: StateFlow<RecorderState>,
    scope: CoroutineScope,
    worker: CoroutineDispatcher,
) {
    private val mutableDrives = MutableStateFlow<List<PastDrive>>(emptyList())
    val drives: StateFlow<List<PastDrive>> = mutableDrives.asStateFlow()
    private val asked = MutableStateFlow(0)

    init {
        scope.launch(worker) {
            // a change while lines are still being drawn starts over with the new list
            combine(state.map { it.drives to it.driveId }.distinctUntilChanged(), asked) { (_, recording), _ -> recording }.collectLatest(::load)
        }
    }

    /** Reads the list again: what the coach said about a drive has been kept. */
    fun refresh() { asked.value++ }

    private suspend fun load(recording: String?) {
        val known = mutableDrives.value.associateBy { it.info }
        val drives = store.list().filter { it.id != recording }.map { PastDrive(it, known[it]?.shape, store.coach(it.id)) }
        mutableDrives.value = drives
        for (drive in drives) if (drive.shape == null) {
            yield()
            val drawn = PastDrive(drive.info, shapes.of(drive.info), drive.coach)
            mutableDrives.value = mutableDrives.value.map { if (it === drive) drawn else it }
        }
    }
}
