package dev.cardiag.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the user is: the live car; one step deeper the list of past drives (D41), the list of scans (D54) or the
 * lessons (D48); one deeper than the list, a drive being played, the last of them also straight from the car (D64); one deeper than the scans, one scan session; and one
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

    /** A drive from the list or, [fromCar], the last one, opened at the car; Back returns there. */
    data class Playing<T>(val drive: T, val fromCar: Boolean = false) : Place<T> { override val depth = 2 }
}

/** A sheet raised over a place: the coach's, on the car, or the one a drive's engine-off line opens, on the car or a past drive. */
enum class Sheet { Coach, DriveDone }

/**
 * Moves between the [Place]s, one step at a time, so no other way between them can be written.
 * [leave] lets go of a drive that is no longer played. It outlives the screen, so turning the phone
 * does not start a drive over. A lesson's example plays at the car, and when it ends the lesson's page comes back.
 * A [sheet] belongs to the place it was opened at: Back closes it first, and leaving the place closes it.
 */
class Navigation<T>(private val leave: (T) -> Unit) {
    private val mutablePlace = MutableStateFlow<Place<T>>(Place.Live)
    val place: StateFlow<Place<T>> = mutablePlace.asStateFlow()

    private val mutableSheet = MutableStateFlow<Sheet?>(null)
    val sheet: StateFlow<Sheet?> = mutableSheet.asStateFlow()

    /** The drive being played, if one is. */
    val playing: T? get() = (place.value as? Place.Playing)?.drive

    /** The lesson whose example is playing, if one is. */
    private var example: String? = null

    fun showDrives() {
        if (place.value == Place.Live) go(Place.Drives)
    }

    fun showScan() {
        if (place.value == Place.Live) go(Place.Scan)
    }

    /** One scan, from the list of scans; [scan] null for a new session. False when not shown: the user is elsewhere. */
    fun showSession(scan: String?): Boolean {
        if (place.value != Place.Scan && place.value !is Place.Session) return false
        go(Place.Session(scan))
        return true
    }

    /** The scan [scan] has begun: a new session being shown becomes that scan's. */
    fun sessionStarted(scan: String) {
        if (place.value == Place.Session(null)) go(Place.Session(scan))
    }

    fun showLessons() {
        if (place.value == Place.Live) go(Place.Lessons)
    }

    fun openLesson(id: String) {
        if (place.value == Place.Lessons) go(Place.Lesson(id))
    }

    /** From a lesson's page, to the car, where its example plays; [exampleEnded] returns to the page. */
    fun playExample() {
        val lesson = place.value as? Place.Lesson ?: return
        example = lesson.id
        go(Place.Live)
    }

    /**
     * No example plays any more. If a lesson's did and the car is still shown, back to that lesson,
     * unless a real [board] took its place: then the car is what is wanted.
     */
    fun exampleEnded(board: Boolean) {
        val id = example ?: return
        example = null
        if (place.value == Place.Live && !board) go(Place.Lesson(id))
    }

    /** Plays [drive], from the list, from the car or in place of the one being played. From anywhere else it is let go at once. */
    fun play(drive: T) {
        val now = place.value
        if (now != Place.Live && now != Place.Drives && now !is Place.Playing) return leave(drive)
        playing?.let(leave)
        go(Place.Playing(drive, fromCar = now == Place.Live || (now as? Place.Playing)?.fromCar == true))
    }

    fun openSheet(sheet: Sheet) {
        mutableSheet.value = sheet
    }

    /** Closes [sheet], if it is the one open. */
    fun closeSheet(sheet: Sheet) {
        mutableSheet.compareAndSet(sheet, null)
    }

    /**
     * The place stays but is shown otherwise for a while: a lesson's example, which has no actions, or the small
     * window. A sheet raised over it is closed, so it is not raised again on coming back.
     */
    fun shownOtherwise() {
        mutableSheet.value = null
    }

    /** One step back: a sheet closes first. False at the live car with no sheet, where Back is not the app's to take. */
    fun back(): Boolean {
        if (mutableSheet.value != null) { mutableSheet.value = null; return true }
        when (val now = place.value) {
            Place.Live -> return false
            Place.Drives, Place.Scan, Place.Lessons -> go(Place.Live)
            is Place.Lesson -> go(Place.Lessons)
            is Place.Session -> go(Place.Scan)
            is Place.Playing -> { leave(now.drive); go(if (now.fromCar) Place.Live else Place.Drives) }
        }
        return true
    }

    /** Every move goes here, so that a sheet never outlives its place. */
    private fun go(to: Place<T>) {
        if (to != mutablePlace.value) mutableSheet.value = null
        mutablePlace.value = to
    }
}
