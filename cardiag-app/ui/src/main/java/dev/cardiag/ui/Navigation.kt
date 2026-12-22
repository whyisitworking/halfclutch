package dev.cardiag.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the user is: the live car; one step deeper the list of past drives (D41), the list of scans (D54) or the
 * lessons (D48); one deeper than the list, a drive being played; one deeper than the scans, one scan session; and one
 * deeper than the lessons, a lesson.
 */
sealed interface Place<out T> {
    val depth: Int

    data object Live : Place<Nothing> { override val depth = 0 }

    data object Drives : Place<Nothing> { override val depth = 1 }

    /** The list of scans (D54). */
    data object Scan : Place<Nothing> { override val depth = 1 }

    data object Lessons : Place<Nothing> { override val depth = 1 }

    data class Lesson(val id: String) : Place<Nothing> { override val depth = 2 }

    /**
     * One scan session (D54): [scan] is its id, or null for the new one being started. Where the user is, and nothing
     * more: the press that asks for a scan is kept apart from it (ScanPress), so coming back here never asks again.
     */
    data class Session(val scan: String?) : Place<Nothing> { override val depth = 2 }

    data class Playing<T>(val drive: T) : Place<T> { override val depth = 2 }
}

/**
 * Moves between the [Place]s, one step at a time, so no other way between them can be written.
 * [leave] lets go of a drive that is no longer played. It outlives the screen, so turning the phone
 * does not start a drive over. A lesson's example plays at the car, and when it ends the lesson's page comes back.
 */
class Navigation<T>(private val leave: (T) -> Unit) {
    private val mutablePlace = MutableStateFlow<Place<T>>(Place.Live)
    val place: StateFlow<Place<T>> = mutablePlace.asStateFlow()

    /** The drive being played, if one is. */
    val playing: T? get() = (place.value as? Place.Playing)?.drive

    /** The lesson whose example is playing as the sample drive, if one is. */
    private var example: String? = null

    fun showDrives() {
        if (place.value == Place.Live) mutablePlace.value = Place.Drives
    }

    fun showScan() {
        if (place.value == Place.Live) mutablePlace.value = Place.Scan
    }

    /** One scan, from the list of scans; [scan] null for a new session. False when not shown: the user is elsewhere. */
    fun showSession(scan: String?): Boolean {
        if (place.value != Place.Scan && place.value !is Place.Session) return false
        mutablePlace.value = Place.Session(scan)
        return true
    }

    /** The scan [scan] has begun: a new session being shown becomes that scan's. */
    fun sessionStarted(scan: String) {
        if (place.value == Place.Session(null)) mutablePlace.value = Place.Session(scan)
    }

    fun showLessons() {
        if (place.value == Place.Live) mutablePlace.value = Place.Lessons
    }

    fun openLesson(id: String) {
        if (place.value == Place.Lessons) mutablePlace.value = Place.Lesson(id)
    }

    /** From a lesson's page, to the car, where its example plays; [exampleEnded] returns to the page. */
    fun playExample() {
        val lesson = place.value as? Place.Lesson ?: return
        example = lesson.id
        mutablePlace.value = Place.Live
    }

    /**
     * The sample drive has stopped. If it was a lesson's example and the car is still shown, back to that lesson,
     * unless a real [board] took its place: then the car is what is wanted.
     */
    fun exampleEnded(board: Boolean) {
        val id = example ?: return
        example = null
        if (place.value == Place.Live && !board) mutablePlace.value = Place.Lesson(id)
    }

    /** Plays [drive], from the list or in place of the one being played. From anywhere else it is let go at once. */
    fun play(drive: T) {
        if (place.value != Place.Drives && place.value !is Place.Playing) return leave(drive)
        playing?.let(leave)
        mutablePlace.value = Place.Playing(drive)
    }

    /** One step back. False at the live car, where Back is not the app's to take. */
    fun back(): Boolean {
        when (val now = place.value) {
            Place.Live -> return false
            Place.Drives, Place.Scan, Place.Lessons -> mutablePlace.value = Place.Live
            is Place.Lesson -> mutablePlace.value = Place.Lessons
            is Place.Session -> mutablePlace.value = Place.Scan
            is Place.Playing -> { leave(now.drive); mutablePlace.value = Place.Drives }
        }
        return true
    }
}
