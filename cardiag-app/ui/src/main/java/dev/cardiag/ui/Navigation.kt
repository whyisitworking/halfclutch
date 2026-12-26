package dev.cardiag.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the user is: the live car; one step deeper History (D41), the list of scans (D54) or Practice (D66); one deeper
 * than History, a past drive's page, the last of them also straight from the car; deeper still, that drive being
 * played; one deeper than the scans, one scan session; and one deeper than Practice, or than the drive whose page
 * leads to it, a lesson.
 */
sealed interface Place<out T> {
    val depth: Int

    data object Live : Place<Nothing> { override val depth = 0 }

    data object Drives : Place<Nothing> { override val depth = 1 }

    /** The list of scans (D54). */
    data object Scan : Place<Nothing> { override val depth = 1 }

    data object Practice : Place<Nothing> { override val depth = 1 }

    data class Lesson<T>(val id: String, val from: Drive<T>? = null) : Place<T> { override val depth get() = if (from == null) 2 else 3 }

    /**
     * One scan session (D54): [scan] is its id, or null for the new one being started. Where the user is, and nothing
     * more: the press that asks for a scan is kept apart from it (ScanPress), so coming back here never asks again.
     */
    data class Session(val scan: String?) : Place<Nothing> { override val depth = 2 }

    /** What a past drive was like, from History or, [fromCar], the last one, opened at the car; Back returns there. */
    data class Drive<T>(val drive: T, val fromCar: Boolean = false) : Place<T> { override val depth = 2 }

    /** The drive of the page [from], being played. */
    data class Playing<T>(val from: Drive<T>) : Place<T> {
        val drive get() = from.drive
        override val depth = 3
    }
}

/** Where Back leads from here; null at the live car. */
fun <T> Place<T>.behind(): Place<T>? = when (this) {
    Place.Live -> null
    Place.Drives, Place.Scan, Place.Practice -> Place.Live
    is Place.Lesson -> from ?: Place.Practice
    is Place.Session -> Place.Scan
    is Place.Playing -> from
    is Place.Drive -> if (fromCar) Place.Live else Place.Drives
}

/**
 * Moves between the [Place]s, one step at a time, so no other way between them can be written.
 * [leave] lets go of a drive that is no longer looked at. It outlives the screen, so turning the phone
 * does not start a drive over. A lesson's example plays at the car, and when it ends the lesson's page comes back.
 */
class Navigation<T>(private val leave: (T) -> Unit) {
    private val mutablePlace = MutableStateFlow<Place<T>>(Place.Live)
    val place: StateFlow<Place<T>> = mutablePlace.asStateFlow()

    /** The drive whose page is shown, if one is. */
    val shown: T? get() = (place.value as? Place.Drive)?.drive

    /** The drive being played, if one is. */
    val playing: T? get() = (place.value as? Place.Playing)?.drive

    /** The lesson whose example is playing, if one is. */
    private var example: Place.Lesson<T>? = null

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

    /** From the car, or once a lesson was chosen to work on, from its page. */
    fun showPractice() {
        when (val now = place.value) {
            Place.Live -> go(Place.Practice)
            is Place.Lesson -> { now.from?.let { leave(it.drive) }; go(Place.Practice) }
            else -> Unit
        }
    }

    /** A lesson, from Practice or from the page of a drive that needs it. */
    fun openLesson(id: String) {
        when (val now = place.value) {
            Place.Practice -> go(Place.Lesson(id))
            is Place.Drive -> go(Place.Lesson(id, now))
            else -> Unit
        }
    }

    /** From a lesson's page, to the car, where its example plays; [exampleEnded] returns to the page. */
    fun playExample() {
        example = place.value as? Place.Lesson ?: return
        go(Place.Live)
    }

    /**
     * No example plays any more. If a lesson's did and the car is still shown, back to that lesson,
     * unless a real [board] took its place: then the car is what is wanted.
     */
    fun exampleEnded(board: Boolean) {
        val lesson = example ?: return
        example = null
        if (place.value == Place.Live && !board) go(lesson) else lesson.from?.let { leave(it.drive) }
    }

    /** The page of [drive], from History, from the car or in place of the one shown. From anywhere else it is let go at once. */
    fun open(drive: T) {
        val now = place.value
        if (now != Place.Live && now != Place.Drives && now !is Place.Drive) return leave(drive)
        shown?.let(leave)
        go(Place.Drive(drive, fromCar = now == Place.Live || (now as? Place.Drive)?.fromCar == true))
    }

    /** Plays the drive whose page is shown. False when none is. */
    fun play(): Boolean {
        val page = place.value as? Place.Drive ?: return false
        go(Place.Playing(page))
        return true
    }

    /** One step back, to what is [behind]. False at the live car, where Back is not the app's to take. */
    fun back(): Boolean {
        val now = place.value
        val to = now.behind() ?: return false
        if (now is Place.Drive) leave(now.drive)
        go(to)
        return true
    }

    private fun go(to: Place<T>) { mutablePlace.value = to }
}
