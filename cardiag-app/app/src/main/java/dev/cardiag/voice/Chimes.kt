package dev.cardiag.voice

import dev.cardiag.coach.Chime
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The two sounds of the coach (D76), made here rather than kept as files: a mistake put right is two rising notes, the best of
 * all four. As in docs/design/coach-voice-2026-12-26.html, but let go of sooner, for the words to follow. [rate] samples a second, one channel.
 */
internal fun Chime.notes(rate: Int): FloatArray = when (this) {
    Chime.PUT_RIGHT -> struck(rate, .62, 9.0, 587.3 to .0, 880.0 to .11)
    Chime.BEST -> struck(rate, .95, 4.0, 659.3 to .0, 830.6 to .09, 987.8 to .18, 1318.5 to .30)
}

/** Struck [notes], each at its time in s, dying away with [decay] and gone after [seconds]. */
private fun struck(rate: Int, seconds: Double, decay: Double, vararg notes: Pair<Double, Double>): FloatArray {
    val out = DoubleArray((seconds * rate).toInt())
    for ((hz, from) in notes) for (i in (from * rate).toInt() until out.size) {
        val t = i / rate.toDouble() - from
        val turn = 2 * PI * hz * t
        out[i] += minOf(t / .006, 1.0) * exp(-t * decay) * (sin(turn) + .25 * sin(2 * turn) + .08 * sin(4.05 * turn))
    }
    val loudest = out.maxOf { kotlin.math.abs(it) }
    val fades = .25 * rate
    return FloatArray(out.size) { i -> (out[i] / loudest * LOUD * minOf(1.0, (out.size - 1 - i) / fades)).toFloat() }
}

/** Beside a voice that reaches 1. */
private const val LOUD = .4
