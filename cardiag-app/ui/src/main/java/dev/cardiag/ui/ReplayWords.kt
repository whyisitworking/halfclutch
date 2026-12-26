package dev.cardiag.ui

import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.Remark
import dev.cardiag.live.LiveSnapshot
import kotlin.math.abs

/** Messages come, but from a car that is not the one the app can read. */
private val LiveSnapshot.unreadable get() = known == false && framesPerSecond > 0

/**
 * What a past drive says at [atMs] (D66), as it would have been while driving: the coach's last remark since [fromMs],
 * where playing began or was moved to, while the coach is [on]; otherwise what the engine does. It goes away as it does
 * while driving (D71), and then only what it is [working] on stands there. [said] is what it may speak about, null while
 * it is being worked out; the one whose moment is [coming], gone to by hand, is named before it comes. While the line is [held] under
 * a finger, a remark whose moment is within [nearMs] is shown. What the coach's button did, [pressed], is told until the
 * coach says something more; what it said before that does not come back.
 */
internal fun replayWords(
    working: String, mode: CoachMode, said: List<Remark>?, coming: Long?, atMs: Long, fromMs: Long, held: Boolean, nearMs: Long, car: LiveSnapshot, heat: Float, waiting: Boolean, pressed: Pressed? = null,
): LiveWords {
    val own = LiveWords(doing(car, heat) ?: when { car.unreadable -> "New to Halfclutch."; waiting -> "One moment."; else -> "Nothing recorded here." }, DRIVE, announced = false)
    val last = if (mode == CoachMode.OFF) null else said?.lastOrNull { it.tMs in maxOf(fromMs, pressed?.atMs ?: 0) + 1..atMs }
    if (pressed != null && !pressed.over && !held && last == null) return pressed.words
    if (mode == CoachMode.OFF || car.unreadable) return own
    if (held) return nearest(said.orEmpty(), atMs, nearMs)?.let { remarked(it) } ?: own.copy(under = working)
    if (said == null) return LiveWords("Reading the drive.", working)
    val next = said.firstOrNull { it.momentMs == coming && atMs < it.tMs && atMs >= it.momentMs - LEAD_MS - 500 }
    return when {
        last != null && atMs - last.tMs < shownMs(last) -> remarked(last, mode).copy(arrives = true)
        next != null -> LiveWords("Coming up.", next.reason.title, arrives = true, key = -next.tMs)
        last == null && pressed == null && atMs - fromMs < SHOWN_MS -> LiveWords("No comments yet.", working, arrives = true, key = fromMs)
        else -> LiveWords("", working, announced = false)
    }
}

/** What the coach says at a moment, as it is written. A screen reader reads it only when nobody else says it. */
internal fun remarked(r: Remark, mode: CoachMode? = null) = LiveWords(r.act, r.why, key = r.tMs, announced = mode == CoachMode.SILENT)

/** What a press of the coach's button did, in [words], at the moment [atMs] of a past drive; [over] once it has been told long enough. */
internal data class Pressed(val words: LiveWords, val atMs: Long, val over: Boolean = false)

/** How long [r] stands there: about as long as it takes to say, and as while driving after that. */
internal fun shownMs(r: Remark) = r.saysMs + STAYS_MS

/** The remark whose moment is nearest to [atMs], if it is within [nearMs]. */
internal fun nearest(said: List<Remark>, atMs: Long, nearMs: Long): Remark? = said.minByOrNull { abs(it.momentMs - atMs) }?.takeIf { abs(it.momentMs - atMs) <= nearMs }

/** A little before [r]'s moment, to hear it: where the drive goes on when it is gone to. */
internal fun before(r: Remark) = (r.momentMs - LANDS_BEFORE_MS).coerceAtLeast(0)

/** Where the drive goes on when the finger is lifted at [atMs]: just before a remark whose moment is as near as [nearMs]. */
internal fun landing(said: List<Remark>, atMs: Long, nearMs: Long): Long = nearest(said, atMs, nearMs)?.let(::before) ?: atMs

/**
 * Where the arrows of a past drive's bar lead from [atMs] (D73): to just before the next comment, or the last one again,
 * or the one before it when that has only begun; and half a minute where there is none. [stops] are the places [before]
 * each comment, in order. Null where it leads nowhere.
 */
internal fun step(stops: List<Long>, atMs: Long, forward: Boolean, lengthMs: Long): Long? {
    if (forward) return if (stops.isEmpty()) (atMs + STEP_MS).coerceAtMost(lengthMs).takeIf { atMs < lengthMs - 1_000 } else stops.firstOrNull { it > atMs }
    val here = stops.lastOrNull { it <= atMs }
    if (here != null && atMs - here > AGAIN_MS) return here
    return stops.lastOrNull { it < (here ?: atMs) } ?: (atMs - STEP_MS).coerceAtLeast(0).takeIf { atMs >= 1_000 }
}

/** Between the arrows: which comment was come to last, of how many, or how far they go. */
internal fun stepWords(stops: List<Long>, atMs: Long): MarkWords {
    val n = stops.count { it <= atMs }
    return if (stops.isEmpty()) MarkWords("30 s", "at a time") else MarkWords(if (n == 0) "${stops.size}" else "$n of ${stops.size}", if (stops.size == 1) "comment" else "comments")
}

private const val LANDS_BEFORE_MS = 3_000L
private const val STEP_MS = 30_000L
/** Played on this long after a comment's place, the arrow leads back to it first. */
private const val AGAIN_MS = 2_000L
