package dev.cardiag.ui

import dev.cardiag.coach.Remark
import dev.cardiag.live.LiveSnapshot
import kotlin.math.abs

/** Messages come, but from a car that is not the one the app can read. */
private val LiveSnapshot.unreadable get() = known == false && framesPerSecond > 0

/**
 * The sentence of a past drive at [atMs] (D66), as it would have been while driving: the coach's last remark since
 * [fromMs], where playing began or was moved to, while the coach is [on]; otherwise what the engine does. [said] is
 * what it may speak about, null while it is being worked out. While the line is [held] under a finger, a remark whose
 * moment is within [nearMs] is shown.
 */
internal fun replayWords(
    caption: String, on: Boolean, said: List<Remark>?, atMs: Long, fromMs: Long, held: Boolean, nearMs: Long, car: LiveSnapshot, heat: Float, waiting: Boolean,
): LiveWords {
    val own = LiveWords(caption, doing(car, heat) ?: when { car.unreadable -> "This car is new to Halfclutch."; waiting -> "One moment."; else -> "Nothing was recorded here." }, announced = false)
    if (!on || car.unreadable) return own
    if (held) return nearest(said.orEmpty(), atMs, nearMs)?.let { LiveWords(caption, it.text, key = it.tMs, announced = false) } ?: own
    if (said == null) return LiveWords(caption, "Reading the drive.")
    val last = said.lastOrNull { it.tMs in fromMs + 1..atMs } ?: return LiveWords(caption, "No comments here yet.", arrives = true, key = fromMs)
    return LiveWords(caption, last.text, arrives = true, soft = atMs - last.tMs >= SOFT_AFTER_MS, key = last.tMs, announced = false)
}

/** The remark whose moment is nearest to [atMs], if it is within [nearMs]. */
internal fun nearest(said: List<Remark>, atMs: Long, nearMs: Long): Remark? = said.minByOrNull { abs(it.momentMs - atMs) }?.takeIf { abs(it.momentMs - atMs) <= nearMs }

/** Where the drive goes on when the finger is lifted at [atMs]: a little before a remark's moment as near as [nearMs], to hear it. */
internal fun landing(said: List<Remark>, atMs: Long, nearMs: Long): Long = nearest(said, atMs, nearMs)?.let { (it.momentMs - LANDS_BEFORE_MS).coerceAtLeast(0) } ?: atMs

/** A step along the drive for who can't drag its line: to just before the next or the last remark, or half a minute where there is none. */
internal fun step(said: List<Remark>, atMs: Long, forward: Boolean, lengthMs: Long): Long {
    val to = if (forward) said.firstOrNull { it.momentMs > atMs + LANDS_BEFORE_MS + 1_000 } else said.lastOrNull { it.momentMs < atMs - 1_000 }
    return (to?.let { it.momentMs - LANDS_BEFORE_MS } ?: (atMs + if (forward) STEP_MS else -STEP_MS)).coerceIn(0, lengthMs)
}

private const val LANDS_BEFORE_MS = 3_000L
private const val STEP_MS = 30_000L
