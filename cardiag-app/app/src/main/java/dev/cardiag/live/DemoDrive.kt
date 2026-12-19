package dev.cardiag.live

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The made-up trip of the approved drawings: start, idle, pull away, cruise, climb, idle. */
class DemoDrive {
    private class Key(val at: Float, val rpm: Float, val load: Float, val egr: Float, val coolant: Float)

    private val keys = listOf(
        Key(0f, 0f, 0f, 0f, 24f), Key(3.4f, 0f, 0f, 0f, 24f), Key(5.2f, 1150f, .3f, .1f, 25f),
        Key(8f, 800f, .12f, .45f, 31f), Key(14f, 790f, .12f, .45f, 44f), Key(17f, 2500f, .85f, .02f, 52f),
        Key(20f, 1700f, .5f, .1f, 60f), Key(24f, 1850f, .35f, .35f, 74f), Key(35f, 1850f, .35f, .35f, 88f),
        Key(38f, 2450f, .95f, 0f, 89f), Key(47f, 2300f, .9f, 0f, 90f), Key(52f, 790f, .1f, .45f, 89f),
        Key(56f, 790f, .1f, .45f, 89f),
    )

    val lengthSeconds: Float = keys.last().at

    fun at(seconds: Float): LiveSnapshot {
        val t = seconds - floor(seconds / lengthSeconds) * lengthSeconds
        val next = keys.indexOfFirst { it.at > t }.coerceAtLeast(1)
        val a = keys[next - 1]
        val b = keys[next]
        val k = ((t - a.at) / (b.at - a.at)).coerceIn(0f, 1f)
        val s = k * k * (3 - 2 * k)
        fun blend(from: Float, to: Float) = from + (to - from) * s
        val rpm = blend(a.rpm, b.rpm)
        val load = blend(a.load, b.load)
        val rail = if (rpm > 40) ((230 + load * 900 + rpm * .04f) / 5).roundToInt() * 5 else 0
        return LiveSnapshot(
            frames = (max(0f, seconds - .3f) * 1073).toLong(), framesPerSecond = 1073,
            types = min(17, floor(max(0f, seconds - .3f) / 2.5f * 17).toInt() + 1), errors = 0,
            engineRpm = rpm, load = load, egr = blend(a.egr, b.egr), railBar = rail,
            coolantC = blend(a.coolant, b.coolant).roundToInt(), likelySpeed = false,
        )
    }

    companion object {
        /** When the demo's engine reaches full warmth. */
        const val WARM_AT = 30f
    }
}
