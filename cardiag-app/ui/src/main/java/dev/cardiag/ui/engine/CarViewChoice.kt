package dev.cardiag.ui.engine

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Which view of the see-through car is shown, live and past alike (D78): the one used last, kept by its name through
 * [keep]. [at] is where the eye is, from one view to the next, and moves by itself once a view is chosen.
 */
@Stable
class CarViewChoice(last: String? = null, private val keep: (String) -> Unit = {}) {
    /** The view chosen, though the eye may still be on its way. */
    internal var shown by mutableStateOf(CarView.entries.find { it.name == last } ?: CarView.DOOR)
        private set

    /** 0 to 3, a little past either end under a finger. Read it only while drawing. */
    internal var at by mutableFloatStateOf(shown.ordinal.toFloat())
        private set

    private var swipe by mutableStateOf<CarSwipe?>(null)

    internal val held get() = swipe != null

    /** Under a finger, or on its way to [shown]. */
    internal val moves get() = held || at != shown.ordinal.toFloat()

    internal fun go(view: CarView, atOnce: Boolean = false) {
        if (view != shown) { shown = view; keep(view.name) }
        if (atOnce) at = view.ordinal.toFloat()
    }

    internal fun next(atOnce: Boolean) = go(CarView.entries[(shown.ordinal + 1) % CarView.entries.size], atOnce)

    /** A frame of [dt] seconds on the way to the chosen view, slower where the engine is one end of it. */
    internal fun step(dt: Float) {
        val to = shown.ordinal.toFloat()
        at += (to - at) * (1 - exp(-dt * if (maxOf(to, at) > CarView.EYES.ordinal) ZOOMS else TURNS))
        if (abs(to - at) < .002f) at = to
    }

    internal fun hold() { swipe = CarSwipe(at, shown.ordinal) }
    /** The finger is [units] to the right of where it came down and [across] above or below it. */
    internal fun drag(units: Float, across: Float = 0f) { swipe?.let { at = it.to(units, across) } }
    internal fun letGo(lifted: Boolean, still: Boolean) {
        val done = swipe ?: return
        swipe = null
        go(CarView.entries[done.end(lifted)], atOnce = still)
    }

    private companion object {
        const val TURNS = 7f
        const val ZOOMS = 4.5f
    }
}

/**
 * One touch of the car, which begins with the eye at [from], perhaps still on its way to the view [chosen]. Its way is
 * measured in the drawing's units.
 */
internal class CarSwipe(private val from: Float, private val chosen: Int = from.roundToInt()) {
    private var units = 0f
    private var furthest = 0f

    /** Where the eye is with the finger [units] to the right of where it came down: a quarter as fast past the ends. */
    fun to(units: Float, across: Float = 0f): Float {
        val away = hypot(units, across)
        if (!away.isFinite()) return from
        this.units = units
        furthest = maxOf(furthest, away)
        val at = from - units / VIEW
        return if (at < 0) at * PAST else if (at > LAST) LAST + (at - LAST) * PAST else at
    }

    /** The view it ends at: a tap shows the next one, and a touch that was taken away none but the one it began at. */
    fun end(lifted: Boolean): Int {
        if (!lifted) return chosen
        if (furthest < TAP) return (chosen + 1) % (LAST + 1)
        return (if (abs(units) > SETTLES) chosen - sign(units).toInt() else chosen).coerceIn(0, LAST)
    }

    private companion object {
        val LAST = CarView.entries.lastIndex
        const val VIEW = 230f
        const val SETTLES = 40f
        const val TAP = 8f
        const val PAST = .25f
    }
}
