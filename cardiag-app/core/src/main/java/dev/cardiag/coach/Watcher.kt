package dev.cardiag.coach

import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import kotlin.math.abs

/**
 * The taught coach's eyes (D65, D76): makes [Ticks] of what the car and the phone say, finds everything the driver does by
 * arithmetic alone ([find]), has the [trees] judge it a second and a half later, [mark]s it on the engine's line, and tells
 * [say] what to say, when its words are true at that very time ([candidate]). It is one and the same for a drive under way
 * and a past one, and finds and judges as poc/coach/live.py does, which taught the trees. [speaks] says what may be spoken
 * about now; whatever may not waits, and is dropped once it is too old. [say] answers whether it was really told; if not, it
 * keeps nothing else waiting. [judged] is for tests.
 */
internal class Watcher(
    private val trees: Trees,
    private val speaks: (Reason) -> Boolean = { true },
    private val judged: (tMs: Long, Happening, DoubleArray) -> Unit = { _, _, _ -> },
    private val mark: (Dot) -> Unit = {},
    private val explains: () -> Boolean = { false },
    private val say: (Remark) -> Boolean,
) : CarListener {
    private val d = Ticks(::row)

    /** A moment at row [t]; a mistake or done well once it has been judged with [chance]. A change up is [ready] when the revs had asked for it. */
    private class Found(val t: Int, val kind: Happening, val ready: Boolean = false) { var fix = false; var good = false; var chance = 0.0; var dot: Done? = null; var hinted = false; var right: Reason? = null }
    private val waiting = ArrayList<Found>()
    private val open = ArrayList<Found>()
    private val ups = ArrayDeque<Found>()

    /** What was done, as its dot stands: a moment that is part of the same thing changes it. It has no [kind] if it needed no judging. */
    private class Done(val t: Int, val kind: Happening?, var verdict: Verdict)
    private val done = ArrayDeque<Done>()

    // where the runs under way began, and the moments whose gears are not yet known
    private var clutchFrom = 0
    private class Run(val first: Int, val last: Int, val ready: Boolean)
    private val clutchRuns = ArrayList<Run>()
    private val clutchUps = ArrayDeque<Int>()
    private var downAt = NEVER
    /** The last change from one known gear to another. */
    private var changedAt = NEVER
    private var brakeEnd = NEVER
    private var rollFrom = -1
    private var liftFrom = -1
    private var gasEnd = NEVER
    private val gasFrom = ArrayDeque<Int>()
    private var pressed = NEVER
    private var lastPress = NEVER
    private var steadyFrom = 0
    private var steady = false
    private var lowest = 0.0
    private var highest = 0.0

    // what needs no judging
    private var coolant: Float? = null
    private var coldRows = 0
    private var coldAt = NEVER
    private var coldTold = true
    private var hardAt = NEVER
    private var hardTold = true
    private var restRows = 0
    private var restAt = NEVER

    // the gear asks for another (D77): for how many rows
    private var lagging = 0
    private var racing = 0
    /** When the revs last asked for the next gear, whether or not that was told, and whether they had when the clutch went down. */
    private var racedAt = NEVER
    private var ready = false
    /** How often the same was asked for without a change of gear in between. */
    private val unheeded = IntArray(Reason.entries.size)
    /** When each was last seen, told or not. */
    private val notedAt = IntArray(Reason.entries.size) { NEVER }
    /** When it last asked for the same as each does. */
    private val askedAt = IntArray(Reason.entries.size) { NEVER }

    /**
     * Whether it may say [reason] at row [j]: the same thing asked for again so soon is one with the first time. Once the gear has
     * changed, a word about the gear is about another.
     */
    private fun rested(reason: Reason, j: Int): Boolean {
        val asked = askedAt[reason.asks.ordinal]
        return j - asked > when {
            reason == Reason.STEADY -> 1_200
            // the same foot off the same pedal
            reason == Reason.ROLL -> SAME_ROWS
            reason.good || reason == Reason.HARDSTOP -> 0
            reason.asks in GEARING && changedAt > asked -> 0
            // asked twice for nothing, it waits
            reason.asks in GEARING && unheeded[reason.asks.ordinal] >= 2 -> if (reason == Reason.HIGHER) 600 else 300
            else -> SAME_ROWS
        }
    }

    /** Nothing more is said before this row: the coach cannot talk over itself. */
    private var quietTo = NEVER
    private val turns = IntArray(Reason.entries.size)
    private val rights = IntArray(Reason.entries.size)
    /** The gear each was last spoken of about: "third again" only after third. */
    private val gears = IntArray(Reason.entries.size)

    /** Whether it has been said on this drive why each matters. */
    private val explained = BooleanArray(Reason.entries.size)
    /** Until when such a reason kept it busy: what cannot be passed over waits for its end. */
    private var whyTo = NEVER

    /** Whether something of row [t] may still be said at row [j]: within [rows], or once a reason that was being given has ended. */
    private fun timely(t: Int, j: Int, rows: Int) = j - t in 0..rows || t in 0..whyTo && j in t..whyTo + LATE_ROWS

    /** A mistake spoken of and not yet put right: when, about which gear, and whether it had come before. */
    private class Pending(val at: Int, val gear: Int, val again: Boolean)
    private val pending = HashMap<Reason, Pending>()
    /** The same for every mistake that was seen, told or not: the dots go by it, and so are the same whatever the coach may say. */
    private val seen = HashMap<Reason, Pending>()
    /** Judged, and not yet known to be a mistake with a name or one put right. */
    private val unsettled = ArrayList<Found>()

    /** The mistake for [reason] that something done at row [t] may put right; long after it, that is no news. */
    private fun mistake(reason: Reason, t: Int, of: Map<Reason, Pending> = pending) = of[reason]?.takeIf { it.at < t && t - it.at < REMEMBERED_ROWS }

    override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) {
        if (moment == null) return
        if (!d.goesOn(tMs)) reset()
        moment.coolant?.let { coolant = it }
        d.heard(moment)
    }

    fun motion(tMs: Long, ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float) = d.motion(tMs, ax, ay, az, gx, gy, gz)

    /** The same drive after a silence: nothing before counts, but which words come next. */
    fun reset() {
        d.clear()
        waiting.clear(); open.clear(); ups.clear(); done.clear(); clutchRuns.clear(); clutchUps.clear(); gasFrom.clear(); pending.clear(); seen.clear(); unsettled.clear()
        clutchFrom = 0; downAt = NEVER; changedAt = NEVER; brakeEnd = NEVER; rollFrom = -1; liftFrom = -1; gasEnd = NEVER; pressed = NEVER; lastPress = NEVER; steadyFrom = 0; steady = false
        coolant = null; coldRows = 0; coldAt = NEVER; coldTold = true; hardAt = NEVER; hardTold = true; restRows = 0; restAt = NEVER; quietTo = NEVER; whyTo = NEVER
        lagging = 0; racing = 0; racedAt = NEVER; ready = false; unheeded.fill(0); notedAt.fill(NEVER); askedAt.fill(NEVER)
    }

    /** Another drive: the first mistake of a kind is the first again. */
    fun begin() {
        reset()
        turns.fill(0)
        rights.fill(0)
        gears.fill(0)
        explained.fill(false)
    }

    private fun row(i: Int) {
        find(i)
        facts(i)
        asks(i)
        val ready = waiting.filter { it.t + Features.AFTER <= i }
        waiting.removeAll(ready)
        for (m in ready) {
            val p = trees.judge(Features.of(d, m.t, m.kind))
            judged(time(m.t), m.kind, p)
            // a lift is no mistake by itself: the braking after it has a dot of its own; nor is an emergency stop, or sitting still after one
            m.fix = p[0] >= SURE && p[0] >= p[1] && p[0] >= p[2] && m.kind != Happening.LIFT && !hard(m) && !m.ready && !(m.kind == Happening.HELD && m.t - hardAt in 0..CALMS_ROWS)
            m.good = p[1] >= SURE && p[1] > p[0] && p[1] >= p[2] && !hard(m)
            m.chance = p.max()
            dot(m, if (m.fix) Verdict.BAD else if (!m.good) Verdict.FINE else if (perfect(m)) Verdict.BEST else Verdict.GOOD)
            // "well lifted" and "you braked too late" cannot both be so
            if (m.fix && m.kind == Happening.BRAKE && braked(m.t) == Reason.PULLBRAKE) done.lastOrNull { it.kind == Happening.LIFT && m.t - it.t in 0..60 && it.verdict > Verdict.FINE }?.let { it.verdict = Verdict.FINE; mark(Dot(time(it.t), Verdict.FINE)) }
            open += m
            unsettled += m
        }
        open.removeAll { i > it.t + LONGEST_ROWS || hard(it) }
        unsettled.removeAll { i > it.t + LONGEST_ROWS || hard(it) || settle(it, i) }
        if (i < quietTo) return
        // one that is not told, as while it polishes, does not keep the rest waiting
        if (fact(i)?.also { tell(it, i) } != null || cue(i)?.let { tell(it, i) } == true) return
        val first = open.sortedWith(compareBy({ !it.fix }, { !it.good }, { -it.chance }, { it.t }, { it.kind.name }))
        for (m in first) {
            val c = candidate(m, i) ?: continue
            open.remove(m)
            tell(c, i)
            return
        }
        for (m in first) {
            if (m.hinted) continue
            val c = hint(m, i) ?: continue
            // it stays open: it may yet turn out to have put a mistake right
            m.hinted = true
            if (tell(c, i)) return
        }
    }

    /** Whether [m] is by row [i] a mistake with a name, or one put right, which its dot then shows. */
    private fun settle(m: Found, i: Int): Boolean {
        val c = candidate(m, i, told = false) ?: return false
        if (c.fixed) {
            seen.remove(c.reason)
            m.right = c.reason
            dot(m, if (m.good && perfect(m)) Verdict.BEST else Verdict.GOOD, news = true)
            return true
        }
        if (c.reason.canBeRight) seen[c.reason] = Pending(i, c.gear, false)
        // praise may yet become more than that
        return c.reason.mistake
    }

    /** Whether it was told. */
    private fun tell(c: Candidate, i: Int): Boolean {
        val reason = c.reason
        val remark = if (c.fixed) {
            Remark(time(i), time(c.t), reason, reason.putRight(rights[reason.ordinal]++, c.gear), again = checkNotNull(pending.remove(reason)).again, fixed = true)
        } else {
            var turn = turns[reason.ordinal]
            val again = reason.mistake && turn > 0
            // the second line says that this gear came again
            if (reason.namesGear && turn % 3 == 1 && gears[reason.ordinal] != c.gear) turn++
            turns[reason.ordinal] = turn + 1
            gears[reason.ordinal] = c.gear
            if (reason.canBeRight) pending[reason] = Pending(i, c.gear, again)
            notedAt[reason.ordinal] = i
            val asked = askedAt[Reason.LOWER.ordinal]
            val still = (reason == Reason.GEAR || reason == Reason.LOWER) && i - asked <= STILL_ROWS && !changedSince(asked)
            val line = if (still) Reason.stillIn(if (reason == Reason.GEAR) c.gear else d.gear(i - 4, i + 1), c.to) else reason.say(turn, c.gear, c.to)
            Remark(time(i), time(c.t), reason, line, again, fixed = false).let { if (explains() && !explained[reason.ordinal]) it.explained() else it }
        }
        if (!say(remark)) return false
        quietTo = i + (remark.saysMs / Ticks.TICK_MS).toInt() + APART_ROWS
        if (!c.fixed && reason.because != null && explains() && !explained[reason.ordinal]) { explained[reason.ordinal] = true; whyTo = quietTo }
        if (!c.fixed) {
            val asks = reason.asks.ordinal
            unheeded[asks] = if (changedAt > askedAt[asks]) 1 else unheeded[asks] + 1
            askedAt[asks] = i
        }
        return true
    }

    private fun changedSince(row: Int) = (clutchUps.lastOrNull() ?: NEVER) > row

    private fun time(row: Int) = d.startMs + row * Ticks.TICK_MS

    private fun add(t: Int, kind: Happening, ready: Boolean = false) {
        val it = Found(t, kind, ready)
        waiting += it
        if (kind == Happening.UP) ups.addLast(it)
        while (ups.isNotEmpty() && ups.first().t < t - 200) ups.removeFirst()
    }

    /** One dot for each thing done, whatever moments it is made of: the worst that was seen of it, or else the best. */
    private fun dot(m: Found, verdict: Verdict, news: Boolean = verdict == Verdict.BEST) {
        val part = m.dot ?: when (m.kind) {
            Happening.PRESS -> done.lastOrNull { m.t - it.t in 0..(if (it.kind == Happening.GAS) 25 else 15) && it.kind in PUSHES }
            Happening.ROLL -> done.lastOrNull { it.kind == Happening.LIFT && m.t - it.t == 45 }
            // the press of a change stands a little before the change itself
            Happening.UP, Happening.DOWN, Happening.PULL, Happening.AWAY -> done.lastOrNull { it.kind == Happening.PRESS && m.t - it.t in 0..3 }
            else -> null
        } ?: done.lastOrNull { it.t == m.t }
        val it = part ?: Done(m.t, m.kind, verdict).also(::did)
        m.dot = it
        if (part != null) {
            val now = if (part.verdict == Verdict.BAD || verdict == Verdict.BAD) Verdict.BAD else maxOf(part.verdict, verdict)
            if (now == part.verdict && !news) return
            part.verdict = now
        }
        mark(Dot(time(it.t), it.verdict, news && it.verdict != Verdict.BAD))
    }

    private fun did(it: Done) { done.addLast(it); if (done.size > 40) done.removeFirst() }

    /** A dot for what needs no judging. */
    private fun plain(t: Int, verdict: Verdict, news: Boolean = false) { did(Done(t, null, verdict)); mark(Dot(time(t), verdict, news)) }

    /** Arithmetic only: what happened, seen as soon as it can be. It does not say if it was good or bad. */
    private fun find(i: Int) {
        val clutch = d.clutch[i]
        val brake = d.brake[i]
        val pedal = d.pedal[i]
        val speed = d.speed[i]
        if (clutch && (i == 0 || !d.clutch[i - 1])) { clutchFrom = i; ready = i - racedAt <= READY_ROWS }
        if (clutch && clutchFrom >= 20 && i - clutchFrom == 79) add(i + 1, Happening.HELD)
        if (!clutch && i > 0 && d.clutch[i - 1]) {
            clutchRuns += Run(clutchFrom, i, ready)
            clutchUps.addLast(i)
            if (clutchUps.size > 10) clutchUps.removeFirst()
        }
        val it = clutchRuns.iterator()
        while (it.hasNext()) { val r = it.next(); if (r.last + 14 == i) { it.remove(); clutchUp(r.first, r.last, r.ready) } }

        if (brake && (i == 0 || !d.brake[i - 1]) && speed >= 5 && i - brakeEnd >= 15) add(i, Happening.BRAKE)
        if (!brake && i > 0 && d.brake[i - 1]) brakeEnd = i

        if (pressed + 9 == i && d.gear(pressed - 5, pressed + 10) != 1) { add(pressed + PRESSED, Happening.PRESS); lastPress = pressed }
        if (i >= 20 && pedal >= 25 && d.pedal[i - 1] < 25 && !clutch && speed > 8 && d.rpm[i] < 1350 && i - pressed > 40) pressed = i

        gas(i)

        if (pedal < 4 && !clutch && !brake && speed > 20) {
            if (rollFrom < 0) rollFrom = i
            if (i - rollFrom == 49) add(i + 1, Happening.ROLL)
        } else rollFrom = -1

        if (pedal < 4 && !clutch && !brake && speed >= 8) {
            if (liftFrom < 0) liftFrom = i
            val s = liftFrom
            if (i - s == 19 && s >= 10 && (s - 10 until s).any { d.pedal[it] >= 8 }) add(s + 5, Happening.LIFT)
        } else liftFrom = -1

        steady(i)
    }

    /** The accelerator pressed in gear, and not as part of a change; pressed again within a second and a half, it is the same press. */
    private fun gas(i: Int) {
        fun on(k: Int) = d.pedal[k] >= 8 && !d.clutch[k]
        if (on(i) && (i == 0 || !on(i - 1)) && i - gasEnd >= 15) gasFrom.addLast(i)
        if (!on(i) && i > 0 && on(i - 1)) gasEnd = i
        val s = gasFrom.firstOrNull()?.takeIf { it + 14 == i } ?: return
        gasFrom.removeFirst()
        if (d.speed[s] >= 3 && (s until s + 5).all(::on) && clutchUps.none { it - s in -15..10 } && lastPress - s !in -5..5) add(s, Happening.GAS)
    }

    private fun clutchUp(s: Int, e: Int, ready: Boolean) {
        val from = if (s >= 20) d.gear(s - 10, s) else 0
        val to = d.gear(e + 3, e + 13)
        when {
            from != 0 && to != 0 && from != to && e - s <= 60 -> { changedAt = e; if (to > from) add(e, Happening.UP, ready) else { downAt = e; add(e, Happening.DOWN) } }
            s >= 20 && d.speed[e] in 5.0..32.0 && (e until e + 15).any { d.pedal[it] >= 15 } -> add(e, Happening.PULL)
            ((e - 30).coerceAtLeast(0)..e).any { d.speed[it] < 3 } && d.speed[e + 14] >= 5 -> add(e, Happening.AWAY)
        }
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

    /** What is plain to see and needs no judging: high revs on a cold engine, an emergency stop, neutral at a standstill. */
    private fun facts(i: Int) {
        val cold = coolant?.let { it < COLD_BELOW } == true
        coldRows = if (cold && d.rpm[i] > COLD_RPM) coldRows + 1 else 0
        if (coldRows == 10 && i - coldAt > 600) { coldAt = i; coldTold = false; plain(i, Verdict.BAD) }

        if (d.brake[i] && d.accel[i] <= -EMERGENCY && i - hardAt > 100) {
            hardAt = i; hardTold = false
            // whatever the braking was judged as, nobody chooses such a stop
            done.lastOrNull { it.kind == Happening.BRAKE && i - it.t in 0..60 }?.let { it.verdict = Verdict.FINE; mark(Dot(time(it.t), Verdict.FINE)) }
            open.removeAll { it.kind == Happening.BRAKE }
        }

        restRows = if (d.speed[i] < 1 && !d.clutch[i] && d.rpm[i] > 500) restRows + 1 else 0
        if (restRows == 30 && mistake(Reason.WAIT, i, seen) != null) { restAt = i; seen.remove(Reason.WAIT); plain(i, Verdict.GOOD, news = true) }
    }

    /** Whether the revs are too low for the gear, or high enough for the next one, with the car in gear and off the brake. */
    private fun asks(i: Int) {
        val g = if (d.clutch[i] || d.brake[i]) 0 else d.gear(i - 4, i + 1)
        lagging = if (g >= 3 && d.rpm[i] < LAGS_RPM && d.speed[i] > 10) lagging + 1 else 0
        // steadily on the accelerator: pressing hard, the driver wants the revs; lifting off, they are about to do something else
        val pulls = d.pedal[i] in 15.0..60.0 && i >= 3 && d.pedal[i] >= d.pedal[i - 3] - 3
        racing = if (g in 1..RACES_RPM.size && d.rpm[i] > RACES_RPM[g - 1] && pulls) racing + 1 else 0
        if (racing >= RACES_ROWS) racedAt = i
    }

    /** The gear to take now: "Take second." before the driver presses, "Third now." while they do. Not over and over. */
    private fun cue(j: Int): Candidate? {
        if (d.turn[j] >= TURNING) return null
        val g = d.gear(j - 4, j + 1)
        val changed = clutchUps.lastOrNull() ?: NEVER
        fun may(reason: Reason) = speaks(reason) && rested(reason, j)
        // foot off, the car may be slowing to a stop, or in neutral, where the clutch lesson has it stay in gear
        val lags = if (d.pedal[j] >= 4) lagging >= 5 else lagging >= 15 && d.rpm[j] > IDLES_RPM && d.accel[j] > -SLOWS
        return when {
            // a change just made is judged first
            lags && j - changed > SOON_ROWS && may(Reason.LOWER) -> Candidate(j, Reason.LOWER, g, to = lower(g, j))
            // nor after changing down on purpose, nor uphill, where the next gear would not pull
            racing >= RACES_ROWS && j - changed > 15 && j - downAt > 100 && (d.pedal[j] < 30 || d.accel[j] >= .3) && may(Reason.HIGHER) -> Candidate(j, Reason.HIGHER, g + 1)
            else -> null
        }
    }

    /** The gear to take instead of [gear]: the highest below it that would not be too high itself. */
    private fun lower(gear: Int, j: Int) = (gear - 1 downTo 2).firstOrNull { g -> Ticks.perKmh(g)?.let { it * d.speed[j] >= TAKES_RPM } == true } ?: 2

    /** What a braking at row [t] that was a mistake followed, or null when that is not plain. */
    private fun braked(t: Int): Reason? = when {
        ((t - 5).coerceAtLeast(0) until t + 15).any { d.turn[it] > TURNING } -> Reason.BEND
        // not when the revs had asked for the change
        ups.any { t - it.t in 0..40 && !it.ready } -> Reason.UPBRAKE
        else -> {
            if (((t - 80).coerceAtLeast(0) until t).any { d.pedal[it] >= 25 } && spedUp(t)) Reason.PULLBRAKE else null
        }
    }

    /** Whether the car had gained 5 km/h in the eight seconds before row [t]. */
    private fun spedUp(t: Int): Boolean {
        var least = Double.MAX_VALUE
        return ((t - 80).coerceAtLeast(0) until t).any { least = minOf(least, d.speed[it]); d.speed[it] - least >= 5 }
    }

    /** With the foot on the accelerator the wait is over. */
    private fun waits(j: Int) = d.pedal[j] < 4

    private fun hard(m: Found) = m.kind == Happening.BRAKE && hardAt - m.t in 0..60

    /** A change down with the revs within 2 % of what the road asks for, and no jerk. */
    private fun perfect(m: Found): Boolean {
        if (m.kind != Happening.DOWN) return false
        val off = off(m.t) ?: return false
        val pull = (m.t until m.t + 12).map { d.accel[it] }
        return abs(off) <= .02 && pull.max() - pull.min() < .6
    }

    /** How far the revs were from what the gear taken at [t] needs, as a part of it. */
    private fun off(t: Int): Double? = Ticks.perKmh(d.gear(t + 3, t + 13))?.let { d.rpm[t - 1] / d.speed[t].coerceAtLeast(5.0) / it - 1 }

    private class Candidate(val t: Int, val reason: Reason, val gear: Int = 0, val fixed: Boolean = false, val to: Int = gear - 1)

    private fun fact(j: Int): Candidate? = when {
        !hardTold && (d.speed[j] < 3 || !d.brake[j]) && timely(hardAt, j, 60) && speaks(Reason.HARDSTOP) -> { hardTold = true; Candidate(hardAt, Reason.HARDSTOP) }
        timely(restAt, j, SOON_ROWS) && mistake(Reason.WAIT, restAt) != null && restRows > 0 && speaks(Reason.WAIT) -> Candidate(restAt, Reason.WAIT, fixed = true)
        !coldTold && coldRows > 0 && j - coldAt <= SOON_ROWS && speaks(Reason.COLD) -> { coldTold = true; Candidate(coldAt, Reason.COLD) }
        else -> null
    }

    /**
     * What to say about [m] at row [j], or null while no words about it are both true and allowed. If it is not to be [told], only
     * whether they are true counts.
     */
    private fun candidate(m: Found, j: Int, told: Boolean = true): Candidate? {
        val before = if (told) pending else seen
        val t = m.t
        val fix = m.fix
        // what was fine is not praised as good; a change down or a braking may still have put a mistake right
        if (!fix && !m.good && m.kind != Happening.DOWN && m.kind != Happening.BRAKE) return null
        // no praise for what another part of it made red
        if (!fix && m.dot?.verdict == Verdict.BAD) return null
        val free = !d.brake[j] && !d.clutch[j] && d.turn[j] < TURNING
        val soon = free && j <= t + SOON_ROWS
        fun lowRpm(from: Int, to: Int) = (from.coerceAtLeast(0) until to.coerceAtMost(j + 1)).minOf { d.rpm[it] }
        // nor the same mistake twice in one breath
        fun of(reason: Reason, gear: Int = 0, now: Boolean = soon, to: Int = gear - 1) = if (now && (!told || speaks(reason) && rested(reason, j) && !(reason.mistake && j - notedAt[reason.ordinal] <= AT_ONCE_ROWS))) Candidate(t, reason, gear, to = to) else null
        /** The mistake spoken of before, put right. */
        fun right(reason: Reason, gear: Int = 0, now: Boolean = soon): Candidate? {
            if (!now || told && (!speaks(reason) || m.right != reason) || mistake(reason, t, before) == null) return null
            return Candidate(t, reason, gear, fixed = true)
        }

        // no praise for driving on in the gear that is too high
        val third = d.gear(j - 8, j + 1) >= 3
        val lugs = third && (d.rpm[j] < STILL_LOW_RPM || j - askedAt[Reason.LOWER.ordinal] <= HEEDED_ROWS)

        when (m.kind) {
            Happening.UP -> {
                val g = d.gear(t + 3, t + 13)
                val low = lowRpm(t + 3, t + 15)
                if (fix) return if (g >= 3 && low < 1300) of(Reason.EARLY, g) else null
                return if (low >= 1250) right(Reason.EARLY, g, soon && before[Reason.EARLY]?.gear == g) ?: of(Reason.GOODUP, g) else null
            }
            Happening.DOWN -> {
                if (fix) return null
                val g = d.gear(t + 3, t + 13)
                if (m.good && perfect(m)) return of(Reason.PERFECT, g)
                // down in time, and it pulls: what was asked for; first at walking pace is not
                val pulls = d.speed[t] <= 40 && d.pedal[j] >= 15 && d.rpm[j] >= 1300 && d.gear(j - 8, j + 1) == g
                right(Reason.GEAR, g, soon && pulls && g >= 2)?.let { return it }
                return if (m.good && off(t)?.let { abs(it) < .15 } == true) of(Reason.MATCH, g) else null
            }
            Happening.PULL, Happening.PRESS, Happening.GAS -> {
                val s = if (m.kind == Happening.PRESS) t - PRESSED else t
                val low = lowRpm(s - 3, s + 15)
                if (!fix) {
                    if (m.kind != Happening.GAS || low < 1000 || d.pedal[j] < 8) return null
                    // "you let the revs build" must be so
                    val built = low >= 1300 || d.rpm[j] >= d.rpm[t] + BUILT_RPM
                    return right(Reason.STRUGGLE, now = soon && built && d.speed[j] >= d.speed[t] + 2) ?: of(Reason.SQUEEZE, now = soon && !lugs && (t..j).all { d.pedal[it] < 35 })
                }
                // nobody pressed hard
                if (m.kind == Happening.GAS && (s until s + 15).maxOf { d.pedal[it] } < 25) return null
                val g = if (m.kind == Happening.PULL) d.gear(s + 3, s + 15) else d.gear(s - 5, s + 10)
                if (low >= 1300) return null
                // it must still be too high: the car may have picked up speed by now
                return if (g >= 3) of(Reason.GEAR, g, soon && d.gear(j - 8, j + 1) == g && d.rpm[j] < STILL_LOW_RPM && (!told || s > askedAt[Reason.LOWER.ordinal]), lower(g, j)) else of(Reason.STRUGGLE)
            }
            Happening.BRAKE -> {
                // over once the foot is off it, or the car stands
                val off = (t until minOf(t + BRAKED_ROWS, j + 1)).firstOrNull { !d.brake[it] || d.speed[it] < STANDS } ?: return null
                // slowed down before the bend, and rolled through it
                val straight = ((t - 5).coerceAtLeast(0) until off).none { d.turn[it] > TURNING }
                if (!fix && straight && j <= off + 50 && (off + 3..j).any { d.turn[it] > TURNING } && (off..j).none { d.brake[it] }) right(Reason.BEND, now = free)?.let { return it }
                if (j > minOf(off + 10, t + BRAKED_ROWS)) return null
                // a jolt after the brake: there was something on the road
                // the clutch may be down: in traffic it mostly is, and the words are short
                val now = (!d.brake[j] && d.turn[j] < TURNING || d.speed[j] < STANDS) && (t + 5..j).none { d.bump[it] >= JOLT }
                if (!fix) {
                    val gentle = m.good && (t until minOf(off + 5, j + 1)).all { -d.accel[it] < 1.8 } && d.speed[t] - (t..j).minOf { d.speed[it] } >= 6
                    if (!gentle) return null
                    val early = (t - 20).coerceAtLeast(0) until t
                    return right(Reason.PULLBRAKE, now = now && off - t <= BRIEF_ROWS && early.all { d.pedal[it] < 4 }) ?: of(Reason.GOODBRAKE, now = now)
                }
                val why = braked(t) ?: return null
                return of(why, now = now)
            }
            Happening.HELD -> return if (fix) of(Reason.WAIT, now = waits(j) && j <= t + 120 && (t..j).all { d.clutch[it] } && ((j - 50).coerceAtLeast(0)..j).all { d.speed[it] < 1 }) else null
            Happening.STEADY -> return if (!fix) of(Reason.STEADY, now = soon && !lugs && abs(d.accel[j]) < .3 && abs(d.speed[j] - d.speed[t - 1]) < 3) else null
            Happening.ROLL -> return if (!fix) of(Reason.ROLL, now = soon && !lugs && d.pedal[j] < 4 && !spedUp(t - 45)) else null
            Happening.AWAY -> return if (!fix) of(Reason.PULLAWAY, now = soon && (t until j).all { abs(d.accel[it + 1] - d.accel[it]) < .4 }) else null
            // a lift was early only if no brake follows it at once; and after speeding up it was none
            Happening.LIFT -> return if (m.good) of(Reason.ROLL, now = soon && j >= t + ROLLS_ROWS && !lugs && d.accel[j] <= 0 && (t..j).all { d.pedal[it] < 4 && !d.brake[it] && !d.clutch[it] } && !spedUp(t)) else null
        }
    }

    /**
     * A small correction of [m], which was neither good nor a mistake (D79): plain arithmetic, only what is so, and only once it is
     * over. The limits come from the judged drives (docs/research/drive-feedback-2026-12-27.md).
     */
    private fun hint(m: Found, j: Int): Candidate? {
        val t = m.t
        if (m.fix || m.good || m.dot?.verdict?.let { it != Verdict.FINE } == true) return null
        // an emergency has nothing to do with small things
        if (j - hardAt <= CALMS_ROWS) return null
        // it may yet put right what was a mistake before, and then it was good
        val mends = when (m.kind) { Happening.BRAKE -> Reason.BEND; Happening.DOWN -> Reason.GEAR; else -> null }
        if (mends != null && mistake(mends, t, seen) != null) return null
        val changed = clutchUps.lastOrNull() ?: NEVER
        val free = d.turn[j] < TURNING && !d.brake[j] && !d.clutch[j] && j <= t + HINT_ROWS
        fun of(reason: Reason, now: Boolean = free) = if (now && speaks(reason) && rested(reason, j)) Candidate(t, reason) else null
        return when (m.kind) {
            Happening.UP, Happening.DOWN -> {
                val off = off(t) ?: return null
                when {
                    // the clutch has been down again since
                    changed > t -> null
                    // with the foot on the brake there was none for the accelerator
                    m.kind == Happening.DOWN -> if (off < -.1 && ((t - 10).coerceAtLeast(0)..t).none { d.brake[it] }) of(Reason.MOREREVS) else null
                    off > .15 -> of(Reason.LETDROP)
                    off < -.15 -> of(Reason.QUICKER)
                    else -> null
                }
            }
            Happening.AWAY -> {
                val idle = ((t - 45).coerceAtLeast(0) until (t - 12).coerceAtLeast(0)).filter { d.clutch[it] && d.pedal[it] < 2 && d.speed[it] < 3 }.map { d.rpm[it] }.sorted()
                val dip = if (idle.size > 5) idle[idle.size / 2] - ((t - 8).coerceAtLeast(0) until t + 8).minOf { d.rpm[it] } else 0.0
                if (changed <= t && dip >= DIPS_RPM) of(Reason.LITTLEREVS) else null
            }
            Happening.PRESS, Happening.GAS -> {
                val rows = (t - 3).coerceAtLeast(0) until t + 10
                val most = rows.maxOf { d.pedal[it + 5] - d.pedal[it] }
                // the foot comes back after a change up faster than it first goes down; after one down it is meant to
                val back = changed >= t - 15
                val well = back && (changed > t || downAt == changed || ups.any { it.t == changed && it.good })
                if (!well && most > if (back) SUDDEN_BACK else SUDDEN) of(Reason.SLOWPEDAL) else null
            }
            Happening.BRAKE -> {
                val off = (t until minOf(t + BRAKED_ROWS, j + 1)).firstOrNull { !d.brake[it] || d.speed[it] < STANDS } ?: return null
                val over = j <= off + 15 && (!d.brake[j] && d.turn[j] < TURNING || d.speed[j] < STANDS)
                // harder than that, there was a reason for it that the coach cannot see; nor is a jolt the driver's doing
                if (over && (t..j).none { d.bump[it] >= JOLT }) of(Reason.SOFTBRAKE, now = -(t..off).minOf { d.accel[it] } in BIT_HARD..TOO_HARD) else null
            }
            Happening.HELD -> of(Reason.NEUTRAL, now = waits(j) && j <= t + 60 && (t..j).all { d.clutch[it] } && ((j - 20).coerceAtLeast(0)..j).all { d.speed[it] < 1 })
            else -> null
        }
    }

    private companion object {
        /** A small correction is about just now. */
        const val HINT_ROWS = 25
        /** So long after an emergency stop there are no small corrections, and nobody has to take neutral. */
        const val CALMS_ROWS = 150
        /** Percent of the accelerator in half a second: from rest, and coming back after a change up. */
        const val SUDDEN = 22
        const val SUDDEN_BACK = 30
        /** m/s²: above what is praised as gentle, and what nobody does without a reason. */
        const val BIT_HARD = 2.0
        const val TOO_HARD = 3.5
        const val DIPS_RPM = 150.0
        const val NEVER = -1_000_000
        /** Where a press of the accelerator stands beside the row its foot went down at: early, so that it is spoken of soon (D71). */
        const val PRESSED = -2
        /** How sure the trees must be, to say something and for a dot that is not [Verdict.FINE]. */
        const val SURE = .4
        /** From the end of one thing said to the next. */
        const val APART_ROWS = 5
        const val SOON_ROWS = 40
        /** The voice may take a little longer than was reckoned. */
        const val LATE_ROWS = 20
        /** The car rolls so long after a lift before it is called early. */
        const val ROLLS_ROWS = 28
        const val LONGEST_ROWS = 121
        /** Below it a gear from the third up is too high; above these the next one turns fast enough, from the first up. */
        const val LAGS_RPM = 1_060.0
        val RACES_RPM = doubleArrayOf(2_300.0, 2_400.0, 2_050.0)
        const val RACES_ROWS = 7
        /** So long after the revs asked for the next gear, a change up was not too early. */
        const val READY_ROWS = 50
        /** The same thing asked for again within this is one with the first time (D79). */
        const val SAME_ROWS = 100
        /** So long after it was asked for, "still in third" is no surprise. */
        const val STILL_ROWS = 400
        val GEARING = setOf(Reason.LOWER, Reason.HIGHER)
        /** A gear that turns this fast is not too high. */
        const val TAKES_RPM = 1_350.0
        /** A little above idling; and m/s², the slowing of a car on its way to a stop. */
        const val IDLES_RPM = 860.0
        const val SLOWS = .5
        const val STILL_LOW_RPM = 1_200.0
        const val AT_ONCE_ROWS = 50
        /** For so long after a word about the gear, the next refers to it. */
        const val HEEDED_ROWS = 80
        /** A mistake put right ten minutes later is no news. */
        const val REMEMBERED_ROWS = 6_000
        const val TURNING = 2.5
        const val STANDS = 2.0
        const val JOLT = 3.5
        /** The longest braking it speaks of. */
        const val BRAKED_ROWS = 100
        /** As long as the brake may be on to have been hardly touched. */
        const val BRIEF_ROWS = 15
        const val BUILT_RPM = 150.0
        /** m/s²: the hardest stop of all the drives it was taught on was 3.6. */
        const val EMERGENCY = 4.5
        const val COLD_BELOW = 60f
        const val COLD_RPM = 2_500.0
        /** Presses of the accelerator that a hard one at low revs may be part of. */
        val PUSHES = setOf(Happening.GAS, Happening.PULL, Happening.UP, Happening.DOWN, Happening.AWAY)
    }
}
