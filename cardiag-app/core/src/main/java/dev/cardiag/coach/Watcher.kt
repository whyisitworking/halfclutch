package dev.cardiag.coach

import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment

/**
 * The taught coach's eyes (D65): makes [Ticks] of what the car and the phone say, finds every moment worth judging by
 * arithmetic alone ([find]), has the [trees] judge it a second and a half later, and tells [say] what to say, when
 * its words are true at that very time ([candidate]). It is one and the same for a drive under way and a past one, and
 * for poc/coach/live.py, which taught the trees. [speaks] says what may be spoken about now; whatever may not
 * waits, and is dropped once it is too old. [judged] is for tests.
 */
internal class Watcher(
    private val trees: Trees,
    private val speaks: (Reason) -> Boolean = { true },
    private val judged: (tMs: Long, Happening, DoubleArray) -> Unit = { _, _, _ -> },
    private val say: (Remark) -> Unit,
) : CarListener {
    private val d = Ticks(::row)

    /** A moment at row [t]; [fix] or not once it has been judged with [chance]. */
    private class Found(val t: Int, val kind: Happening) { var fix = false; var chance = 0.0 }
    private val waiting = ArrayList<Found>()
    private val open = ArrayList<Found>()
    private val ups = ArrayDeque<Int>()

    // where the runs under way began, and the moments whose gears are not yet known
    private var clutchFrom = 0
    private var clutchRuns = ArrayList<IntRange>()
    private var brakeEnd = NEVER
    private var rollFrom = -1
    private var pressed = NEVER
    private var steadyFrom = 0
    private var steady = false
    private var lowest = 0.0
    private var highest = 0.0

    private var lastSaid = NEVER
    private val turns = IntArray(Reason.entries.size)

    override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) {
        if (moment == null) return
        if (!d.goesOn(tMs)) reset()
        d.heard(moment)
    }

    fun motion(tMs: Long, ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float) = d.motion(tMs, ax, ay, az, gx, gy, gz)

    /** A new drive, or the same after a silence: nothing before counts. */
    fun reset() {
        d.clear()
        waiting.clear(); open.clear(); ups.clear(); clutchRuns.clear()
        clutchFrom = 0; brakeEnd = NEVER; rollFrom = -1; pressed = NEVER; steadyFrom = 0; steady = false; lastSaid = NEVER
    }

    private fun row(i: Int) {
        find(i)
        val ready = waiting.filter { it.t + Features.AFTER <= i }
        waiting.removeAll(ready)
        for (m in ready) {
            val p = trees.judge(Features.of(d, m.t, m.kind))
            judged(time(m.t), m.kind, p)
            m.fix = p[0] >= SURE && p[0] >= p[1] && p[0] >= p[2]
            m.chance = p.max()
            if (m.fix || p[1] >= SURE && p[1] > p[0] && p[1] >= p[2]) open += m
        }
        open.removeAll { i > it.t + LONGEST_ROWS }
        if (i - lastSaid < BETWEEN_ROWS) return
        val best = open.sortedWith(compareBy({ -it.chance }, { it.t }, { it.kind.name })).firstNotNullOfOrNull { m -> candidate(m, i)?.let { m to it } } ?: return
        val (m, c) = best
        open.remove(m)
        lastSaid = i
        say(Remark(time(i), time(m.t), c.reason, c.reason.say(turns[c.reason.ordinal]++, c.gear)))
    }

    private fun time(row: Int) = d.startMs + row * Ticks.TICK_MS

    private fun add(t: Int, kind: Happening) {
        waiting += Found(t, kind)
        if (kind == Happening.UP) ups.addLast(t)
        while (ups.isNotEmpty() && ups.first() < t - 200) ups.removeFirst()
    }

    /** Arithmetic only: what happened, seen as soon as it can be. It does not say if it was good or bad. */
    private fun find(i: Int) {
        val clutch = d.clutch[i]
        val brake = d.brake[i]
        if (clutch && (i == 0 || !d.clutch[i - 1])) clutchFrom = i
        if (clutch && clutchFrom >= 20 && i - clutchFrom == 79) add(i + 1, Happening.HELD)
        if (!clutch && i > 0 && d.clutch[i - 1] && clutchFrom >= 20) clutchRuns += clutchFrom..i
        val it = clutchRuns.iterator()
        while (it.hasNext()) { val r = it.next(); if (r.last + 14 == i) { it.remove(); clutchUp(r.first, r.last) } }

        if (brake && (i == 0 || !d.brake[i - 1]) && d.speed[i] >= 20 && i - brakeEnd >= 30) add(i, Happening.BRAKE)
        if (!brake && i > 0 && d.brake[i - 1]) brakeEnd = i

        if (pressed + 9 == i && d.gear(pressed - 5, pressed + 10) != 1) add(pressed + PRESSED, Happening.PRESS)
        if (i >= 20 && d.pedal[i] >= 25 && d.pedal[i - 1] < 25 && !clutch && d.speed[i] > 8 && d.rpm[i] < 1350 && i - pressed > 40) pressed = i

        if (d.pedal[i] < 4 && !clutch && !brake && d.speed[i] > 20) {
            if (rollFrom < 0) rollFrom = i
            if (i - rollFrom == 49) add(i + 1, Happening.ROLL)
        } else rollFrom = -1

        steady(i)
    }

    private fun clutchUp(s: Int, e: Int) {
        val from = d.gear(s - 10, s)
        val to = d.gear(e + 3, e + 13)
        if (from != 0 && to != 0 && from != to && e - s <= 60) add(e, if (to > from) Happening.UP else Happening.DOWN)
        else if (d.speed[e] in 5.0..32.0 && (e until e + 15).any { d.pedal[it] >= 15 }) add(e, Happening.PULL)
    }

    /** Twenty seconds within 6 km/h and no pedal but the accelerator; then as long as it lasts it is the same stretch. */
    private fun steady(i: Int) {
        if (steady) {
            lowest = minOf(lowest, d.speed[i]); highest = maxOf(highest, d.speed[i])
            if (highest - lowest <= 6 && !d.brake[i] && !d.clutch[i]) return
            steady = false
            steadyFrom = i + 50
        }
        if (i != steadyFrom + 199) return
        val rows = steadyFrom..i
        lowest = rows.minOf { d.speed[it] }; highest = rows.maxOf { d.speed[it] }
        if (d.speed[steadyFrom] > 18 && highest - lowest <= 6 && rows.none { d.brake[it] || d.clutch[it] }) {
            steady = true
            add(i + 1, Happening.STEADY)
        } else steadyFrom += 5
    }

    private class Candidate(val reason: Reason, val gear: Int = 0)

    /** What to say about [m] at row [j], or null while no words about it are both true and allowed. */
    private fun candidate(m: Found, j: Int): Candidate? {
        val t = m.t
        val fix = m.fix
        val free = !d.brake[j] && !d.clutch[j] && d.turn[j] < TURNING
        val soon = free && j <= t + SOON_ROWS
        fun lowRpm(from: Int, to: Int) = (from.coerceAtLeast(0) until to.coerceAtMost(j + 1)).minOf { d.rpm[it] }
        fun of(reason: Reason, gear: Int = 0, now: Boolean = soon) = if (now && speaks(reason)) Candidate(reason, gear) else null

        when (m.kind) {
            Happening.UP, Happening.DOWN -> {
                val g = d.gear(t + 3, t + 13)
                if (m.kind == Happening.UP) {
                    val low = lowRpm(t + 3, t + 15)
                    if (fix) return if (g >= 3 && low < 1300) of(Reason.EARLY, g) else null
                    return if (low >= 1250) of(Reason.GOODUP, g) else null
                }
                val needs = Ticks.perKmh(g) ?: return null
                return if (!fix && kotlin.math.abs(d.rpm[t - 1] / d.speed[t].coerceAtLeast(5.0) / needs - 1) < .15) of(Reason.MATCH, g) else null
            }
            Happening.PULL, Happening.PRESS -> {
                if (!fix) return null
                val s = if (m.kind == Happening.PULL) t else t - PRESSED
                val g = if (m.kind == Happening.PULL) d.gear(s + 3, s + 15) else d.gear(s - 5, s + 10)
                if (lowRpm(s - 3, s + 15) >= 1300) return null
                // "You're in 3rd" must still be so
                return if (g >= 3) of(Reason.GEAR, g, soon && d.gear(j - 8, j + 1) == g) else of(Reason.STRUGGLE)
            }
            Happening.BRAKE -> {
                val off = (t until minOf(t + 60, j + 1)).firstOrNull { !d.brake[it] } ?: return null
                if (j > minOf(off + 10, t + 60)) return null
                // a jolt after the brake: there was something on the road
                val now = free && (t + 5..j).none { d.bump[it] >= JOLT }
                if (!fix) return if ((t until minOf(off + 5, j + 1)).all { -d.accel[it] < 1.8 } && d.speed[t] - (t..j).minOf { d.speed[it] } >= 6) of(Reason.GOODBRAKE, now = now) else null
                val before = (t - 80).coerceAtLeast(0) until t
                return when {
                    ((t - 5).coerceAtLeast(0) until t + 15).any { d.turn[it] > TURNING } -> of(Reason.BEND, now = now)
                    ups.any { t - it in 0..40 } -> of(Reason.UPBRAKE, now = now)
                    before.any { d.pedal[it] >= 40 } && before.maxOf { d.speed[it] } - before.minOf { d.speed[it] } >= 5 -> of(Reason.PULLBRAKE, now = now)
                    else -> null
                }
            }
            Happening.HELD -> return if (fix) of(Reason.WAIT, now = j <= t + 120 && (t..j).all { d.clutch[it] } && ((j - 50).coerceAtLeast(0)..j).all { d.speed[it] < 1 }) else null
            Happening.STEADY -> return if (!fix) of(Reason.STEADY) else null
            Happening.ROLL -> return if (!fix) of(Reason.ROLL, now = soon && d.pedal[j] < 4) else null
        }
    }

    private companion object {
        const val NEVER = -1_000
        /** Where a press of the accelerator stands beside the row its foot went down at: early, so that it is spoken of soon (D71). */
        const val PRESSED = -2
        /** How sure the trees must be. */
        const val SURE = .5
        /** The coach cannot talk over itself. */
        const val BETWEEN_ROWS = 40
        const val SOON_ROWS = 40
        const val LONGEST_ROWS = 121
        const val TURNING = 2.5
        const val JOLT = 3.5
    }
}
