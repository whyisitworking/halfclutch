package dev.cardiag.ui

import androidx.activity.BackEventCompat
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** The two screens of a change: what is there, what comes, and how far that has got. */
internal interface Pages<T> {
    val current: T
    val target: T
    val part: Float
    suspend fun seek(part: Float, to: T)
    suspend fun animate(to: T)
    suspend fun snap(to: T)
}

internal class SeekablePages<T>(first: T) : Pages<T> {
    val state = SeekableTransitionState(first)
    override val current get() = state.currentState
    override val target get() = state.targetState
    override val part get() = state.fraction
    override suspend fun seek(part: Float, to: T) = state.seekTo(part, to)
    override suspend fun animate(to: T) = state.animateTo(to)
    override suspend fun snap(to: T) = state.snapTo(to)
}

/**
 * Turns one screen into the next, by itself or as far as a finger has it (D75): while Back is swiped, the screen it leads
 * to comes as it would after a press, and what both have in common goes along ([crossing]). Let go, it goes on from there;
 * swiped back, all of it returns. With animations off ([still]), Back only counts once it is let go. On the screen's
 * thread only.
 */
internal class Turn<T>(private val pages: Pages<T>, private val scope: CoroutineScope) {
    var crossing: Crossing? = null
    var still = false
    private var leading: Job? = null
    private var returning: Job? = null

    /** Where the app is, and how often it has gone somewhere: a swipe overtaken by that has no more say. */
    private var place = pages.current
    private var went = 0

    /** To [place], from wherever it is. */
    suspend fun to(place: T) {
        this.place = place
        went++
        leading?.cancel()
        returning?.cancel()
        crossing?.letGo()
        if (pages.current != place || pages.target != place) pages.animate(place)
    }

    /** A swipe back to [behind], the screen Back leads to, or null where it leads to none; then [back], unless it was swiped back. */
    suspend fun follow(swipe: Flow<BackEventCompat>, behind: T?, back: () -> Unit) {
        val here = pages.current
        val began = went
        // one already going back may be caught again; any other change comes to its end first
        val led = behind != null && !still && (pages.target == here || returning?.isActive == true && pages.target == behind)
        // apart from the finger: showing a screen takes a while, and the next swipe, begun meanwhile, would undo this one
        val at = MutableStateFlow<Float?>(null)
        if (led) {
            returning?.cancel()
            leading = scope.launch { at.filterNotNull().collect { lead(behind!!, it) } }
        }
        try {
            swipe.collect { at.value = led(it.progress) }
            if (led) leading?.cancel()
            // a press may have led there while the finger was still down
            if (went == began || place != behind) back()
        } catch (e: CancellationException) {
            if (led) leading?.cancel()
            if (led && went == began) returning = scope.launch { stay(here, behind!!) }
            throw e
        }
    }

    private suspend fun lead(to: T, part: Float) {
        crossing?.lead(part * TURNS_MS / CROSSES_MS)
        pages.seek(part, to)
    }

    /** All goes back to where it was, the sooner the less far it had come, and [here] stays. */
    private suspend fun stay(here: T, behind: T) {
        if (pages.target == behind) {
            val from = pages.part
            val ms = (RETURNS_MS * from / LED).coerceAtLeast(1f)
            val began = withFrameNanos { it }
            do {
                val k = ((withFrameNanos { it } - began) / 1e6f / ms).coerceAtMost(1f)
                lead(behind, from * (1 - ENTERS.transform(k)))
            } while (k < 1)
        }
        crossing?.stay()
        pages.snap(here)
    }
}

/**
 * How much of the change a swipe has done that is [swiped] of the way: most of it early on, as Android asks for, so that
 * the screen behind is seen before the finger has to decide; and never all of it, so that letting go still does something.
 */
internal fun led(swiped: Float) = LED * SWIPED.transform(swiped.coerceIn(0f, 1f))

private val SWIPED = CubicBezierEasing(0f, 0f, 0f, 1f)
private const val LED = .7f
private const val TURNS_MS = LEAVES_MS + ENTERS_MS
private const val RETURNS_MS = 220
