package dev.cardiag.ui

import dev.cardiag.coach.DriveCoach
import dev.cardiag.recording.PastDrive
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The newest past drive, and where in it the user marked moments, each a part of the whole. */
class LastDrive(val past: PastDrive, val marks: List<Float>)

/** What the live screen has to show away from the car: the [last] drive, or none before the first. */
class Home(val last: LastDrive?)

/**
 * Follows the newest of the past [drives] that is the user's own: older versions could record their sample (D59). Their list is empty until it has been read, which looks the same as having
 * none, so storage is asked whether [anyKept] before the screen for the first time is shown. [marks] are a drive's
 * marked moments, in ms. Storage is read on [io].
 */
class HomeModel(drives: Flow<List<PastDrive>>, private val anyKept: () -> Boolean, private val marks: (id: String) -> List<Long>, scope: CoroutineScope, io: CoroutineDispatcher) {
    private val mutableHome = MutableStateFlow<Home?>(null)
    val home: StateFlow<Home?> = mutableHome.asStateFlow()

    init {
        scope.launch {
            drives.map { list -> list.firstOrNull { !it.info.demo } }.distinctUntilChanged().collectLatest { newest ->
                if (newest == null) {
                    if (!withContext(io) { anyKept() }) mutableHome.value = Home(null)
                } else {
                    val length = newest.info.lengthMs.coerceAtLeast(1)
                    val at = withContext(io) { marks(newest.info.id) }
                    mutableHome.value = Home(LastDrive(newest, at.map { (it.toFloat() / length).coerceIn(0f, 1f) }))
                }
            }
        }
    }
}

/** How the last drive went, in a sentence: never better than the coach found it. */
internal fun lastDriveWent(coach: DriveCoach?): String {
    val summary = coach?.summary
    return when {
        summary != null && summary.well.isNotEmpty() && summary.well.size >= summary.improve.size -> "Your last drive went well."
        summary != null && summary.improve.isNotEmpty() -> "Your last drive left something to work on."
        coach?.review != null -> "You practised ${coach.review!!.title.lowercase()} on your last drive."
        else -> "Here’s your last drive."
    }
}
