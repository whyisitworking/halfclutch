package dev.cardiag.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the user is: the live car; one step deeper the list of past drives (D41), the Scan screen (D46) or the
 * lessons (D48); one deeper than the list, a drive being played, and one deeper than the lessons, a lesson.
 */
sealed interface Place<out T> {
    val depth: Int

    data object Live : Place<Nothing> { override val depth = 0 }

    data object Drives : Place<Nothing> { override val depth = 1 }

    data object Scan : Place<Nothing> { override val depth = 1 }

    data object Lessons : Place<Nothing> { override val depth = 1 }

    data class Lesson(val id: String) : Place<Nothing> { override val depth = 2 }

    data class Playing<T>(val drive: T) : Place<T> { override val depth = 2 }
}

/**
 * Moves between the [Place]s, one step at a time, so no other way between them can be written.
 * [leave] lets go of a drive that is no longer played. It outlives the screen, so turning the phone
 * does not start a drive over.
 */
class Navigation<T>(private val leave: (T) -> Unit) {
    private val mutablePlace = MutableStateFlow<Place<T>>(Place.Live)
    val place: StateFlow<Place<T>> = mutablePlace.asStateFlow()

    /** The drive being played, if one is. */
    val playing: T? get() = (place.value as? Place.Playing)?.drive

    fun showDrives() {
        if (place.value == Place.Live) mutablePlace.value = Place.Drives
    }

    fun showScan() {
        if (place.value == Place.Live) mutablePlace.value = Place.Scan
    }

    fun showLessons() {
        if (place.value == Place.Live) mutablePlace.value = Place.Lessons
    }

    fun openLesson(id: String) {
        if (place.value == Place.Lessons) mutablePlace.value = Place.Lesson(id)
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
            is Place.Playing -> { leave(now.drive); mutablePlace.value = Place.Drives }
        }
        return true
    }
}
