package dev.cardiag.recording

import dev.cardiag.coach.Remark
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.Mark
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** [shape] and [said], what the coach says about it, are null until they have been worked out; [marks] are the moments the user marked. */
class PastDrive(val info: DriveInfo, val shape: DriveShape?, val said: List<Remark>?, val marks: List<Long>)

/** The drives of the past, newest first, kept up to date as drives end and are repaired. */
class DriveLibrary(
    private val store: DriveStore,
    private val shapes: DriveShapes,
    private val remarks: DriveRemarks,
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

    /** Reads the list again: a moment of a past drive was marked. */
    fun refresh() { asked.value++ }

    private suspend fun load(recording: String?) {
        val known = mutableDrives.value.associateBy { it.info }
        val drives = store.list().filter { it.id != recording }.map { PastDrive(it, known[it]?.shape, known[it]?.said, store.marks(it.id).filter { m -> m.by == "you" }.map(Mark::tMs).sorted()) }
        mutableDrives.value = drives
        // every line first, which is what the list shows; then what the coach says, which takes longer
        for (drive in drives) if (drive.shape == null) { yield(); put(drive.info) { PastDrive(it.info, shapes.of(it.info), it.said, it.marks) } }
        for (drive in drives) if (drive.said == null) {
            // given up at once when the list changes: a drive just saved, or a moment just marked, does not wait for it
            val wanted = currentCoroutineContext()
            val said = remarks.of(drive.info) { wanted.isActive }
            yield()
            put(drive.info) { PastDrive(it.info, it.shape, said, it.marks) }
        }
    }

    private inline fun put(info: DriveInfo, made: (PastDrive) -> PastDrive) {
        val now = made(mutableDrives.value.firstOrNull { it.info == info } ?: return)
        mutableDrives.value = mutableDrives.value.map { if (it.info == info) now else it }
    }
}
