package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The points added on 22 December 2026: each found, each missed by a little, and none on signals that are not known. */
class PointDetectorsTest {
    private val book = RuleBook.load()

    /** Warm, 40 km/h in gear, foot off everything. Every signal known. */
    private fun rolling(t: Long) = Moment(
        tMs = t, rpm = 1_600f, kmh = 40f, effort = 0.1f, pedal = 0f, coolant = 85f,
        clutch = false, brake = false, turning = false, jolt = 0f, turnRate = 0f,
    )

    private fun moments(fromMs: Long, toMs: Long, shape: Moment.() -> Moment = { this }) =
        (fromMs until toMs step 100).map { rolling(it).shape() }

    private fun detectors(vararg ids: String) = ids.map { id -> detectorFor(book.rules.single { it.id == id }) }

    /** Plays [ms] through the detectors as the coach does; the findings of the last one. */
    private fun play(ds: List<Detector>, ms: List<Moment>): List<Finding> {
        val recent = Recent()
        val found = mutableListOf<Finding>()
        for (m in ms) { recent.add(m); ds.hear(m, recent, clean = {}, found = { found += it }) }
        return found.filter { it.ruleId == ds.last().rule.id }
    }

    private fun times(id: String, ms: List<Moment>) = play(detectors(id), ms).map { it.tMs }

    /** Finds nothing, and counts no chance as clean, when [hide] takes a signal away. */
    private fun unknown(id: String, ms: List<Moment>, vararg hide: Moment.() -> Moment) {
        for (h in hide) {
            val d = detectors("rough-shift", id)
            assertTrue(id, play(d, ms.map { m -> h(m) }).isEmpty())
            assertEquals(id, 0, d.last().clean)
        }
    }

    // gear changes

    /** Speeding up from 20 km/h, the clutch down at 4 s for [heldMs] from [rpm], with [pedal] before it. */
    private fun changeUp(rpm: Float = 2_000f, heldMs: Long = 800, pedal: Float = 25f, after: Float = 1_500f) = moments(0, 8_000) {
        val down = tMs in 4_000 until 4_000 + heldMs
        copy(kmh = 20f + tMs / 400f, rpm = if (tMs <= 4_000) rpm else if (down) 1_500f else if (tMs == 4_000 + heldMs) 1_500f else after, pedal = if (down) 0f else pedal, clutch = down)
    }

    @Test fun goodChange() {
        val shift = arrayOf("rough-shift", "good-change")
        // told half a second after the clutch is up, once the change is known not to be rough
        assertEquals(listOf(5_400L), play(detectors(*shift), changeUp()).map { it.tMs })
        for (miss in listOf(changeUp(rpm = 1_500f), changeUp(rpm = 2_600f), changeUp(heldMs = 1_700), changeUp(after = 1_900f))) {
            val d = detectors(*shift)
            assertTrue(play(d, miss).isEmpty())
            assertEquals(1, d.last().chances)
        }
        unknown("good-change", changeUp(), { copy(rpm = null) }, { copy(clutch = null) }, { copy(kmh = null) })
    }

    @Test fun lateUpshift() {
        val shift = arrayOf("rough-shift", "late-upshift")
        assertEquals(1, play(detectors(*shift), changeUp(rpm = 2_700f)).size)
        assertTrue("in the easy band", play(detectors(*shift), changeUp(rpm = 2_400f)).isEmpty())
        assertTrue("in a hurry", play(detectors(*shift), changeUp(rpm = 2_700f, pedal = 60f)).isEmpty())
        assertTrue("a pedal not known may be heavy", play(detectors(*shift), changeUp(rpm = 2_700f).map { it.copy(pedal = null) }).isEmpty())
        unknown("late-upshift", changeUp(rpm = 2_700f), { copy(rpm = null) }, { copy(clutch = null) })
    }

    @Test fun oneChangeIsNeverBothGoodAndLateOrRough() {
        for (rpm in 1_400..3_000 step 100) for (after in listOf(1_500f, 1_900f)) {
            val ds = detectors("rough-shift", "good-change", "late-upshift")
            play(ds, changeUp(rpm = rpm.toFloat(), after = after))
            val (rough, good, late) = ds.map { it.found }
            assertTrue("$rpm $after", good == 0 || rough + late == 0)
        }
    }

    // rolling

    /** On the pedal, off it at 2 s, then the brake at [brakeAt]. */
    private fun lift(brakeAt: Long, rpm: Float = 1_600f) = moments(0, 9_000) { copy(pedal = if (tMs < 2_000) 20f else 0f, rpm = rpm, brake = tMs >= brakeAt) }

    @Test fun earlyLift() {
        assertEquals(listOf(5_000L), times("early-lift", lift(5_000)))
        val d = detectors("early-lift")
        assertTrue("braked too soon", play(d, lift(4_000)).isEmpty())
        assertEquals(1, d.single().clean)
        assertTrue("out of gear", times("early-lift", lift(5_000, rpm = 780f)).isEmpty())
        unknown("early-lift", lift(5_000), { copy(pedal = null) }, { copy(brake = null) }, { copy(clutch = null) }, { copy(rpm = null) }, { copy(kmh = null) })
    }

    @Test fun coasting() {
        fun off(ms: Long) = moments(0, 9_000) { copy(pedal = if (tMs in 2_000 until 2_000 + ms) 0f else 20f) }
        assertEquals(listOf(6_000L), times("coasting", off(4_000)))
        assertTrue("too short", times("coasting", off(2_000)).isEmpty())
        assertTrue("the brake makes it an early lift", times("coasting", lift(6_000)).isEmpty())
        assertTrue("too slow", times("coasting", off(4_000).map { it.copy(kmh = 15f, rpm = 1_000f) }).isEmpty())
        unknown("coasting", off(4_000), { copy(pedal = null) }, { copy(brake = null) }, { copy(clutch = null) }, { copy(rpm = null) }, { copy(kmh = null) })
    }

    @Test fun coastingOutOfGear() {
        fun roll(ms: Long, rpm: Float = 790f) = moments(0, 9_000) { val on = tMs in 2_000 until 2_000 + ms; copy(kmh = 50f, pedal = if (on) 0f else 20f, rpm = if (on) rpm else 1_600f) }
        assertEquals("once a roll", listOf(5_000L), times("coasting-neutral", roll(6_000)))
        assertTrue("too short", times("coasting-neutral", roll(2_500)).isEmpty())
        val geared = detectors("coasting-neutral")
        assertTrue(play(geared, roll(6_000, rpm = 1_400f)).isEmpty())
        assertEquals(1, geared.single().clean)
        // with the clutch down it is another rule's
        assertTrue(times("coasting-neutral", roll(6_000).map { it.copy(clutch = it.pedal == 0f) }).isEmpty())
        unknown("coasting-neutral", roll(6_000), { copy(pedal = null) }, { copy(brake = null) }, { copy(clutch = null) }, { copy(rpm = null) }, { copy(kmh = null) })
    }

    // a steady speed

    @Test fun steadySpeed() {
        fun hold(ms: Long, swing: Float = 0f) = moments(0, ms) { copy(kmh = 50f + tMs / 1_000 % 3, pedal = 20f + if (tMs / 2_000 % 2 == 0L) swing else 0f) }
        assertEquals("once a stretch", listOf(20_000L), times("steady-speed", hold(45_000)))
        assertTrue("too short", times("steady-speed", hold(19_900)).isEmpty())
        assertTrue("a restless foot", times("steady-speed", hold(45_000, swing = 20f)).isEmpty())
        assertTrue("speeding up", times("steady-speed", moments(0, 45_000) { copy(kmh = 30f + tMs / 1_000f) }).isEmpty())
        assertTrue("braked", times("steady-speed", hold(30_000).map { it.copy(brake = it.tMs == 15_000L) }).isEmpty())
        unknown("steady-speed", hold(45_000), { copy(pedal = null) }, { copy(brake = null) }, { copy(clutch = null) }, { copy(kmh = null) })
    }

    @Test fun restlessPedal() {
        fun foot(swing: Float, everyMs: Long = 2_000) = moments(0, 30_000) { copy(kmh = 50f, pedal = 20f + if (tMs / everyMs % 2 == 0L) swing else 0f) }
        val d = detectors("restless-pedal")
        assertEquals("once a stretch", 1, play(d, foot(20f)).size)
        assertEquals(1, d.single().chances)
        val calm = detectors("restless-pedal")
        assertTrue(play(calm, foot(12f)).isEmpty())
        assertTrue("slowly", times("restless-pedal", foot(20f, everyMs = 6_000)).isEmpty())
        assertTrue("the speed moves with it", times("restless-pedal", foot(20f).map { it.copy(kmh = 30f + it.tMs / 1_000f) }).isEmpty())
        unknown("restless-pedal", foot(20f), { copy(pedal = null) }, { copy(brake = null) }, { copy(clutch = null) }, { copy(kmh = null) })
    }

    @Test fun oneStretchIsNeverBothSteadyAndRestless() {
        for (swing in 0..40 step 5) for (every in listOf(1_000L, 2_000L, 4_000L, 5_000L)) {
            val ds = detectors("steady-speed", "restless-pedal")
            play(ds, moments(0, 30_000) { copy(kmh = 50f, pedal = 20f + if (tMs / every % 2 == 0L) swing.toFloat() else 0f) })
            assertTrue("$swing $every", ds.count { it.found > 0 } <= 1)
        }
    }

    @Test fun brakeTaps() {
        fun taps(everyMs: Long, count: Int, kmh: Float = 30f) = moments(0, 60_000) { copy(kmh = kmh, brake = tMs >= 1_000 && (tMs - 1_000) % everyMs < 1_000 && (tMs - 1_000) / everyMs < count) }
        assertEquals("on the fourth", listOf(25_000L), times("brake-taps", taps(8_000, 4)))
        val three = detectors("brake-taps")
        assertTrue(play(three, taps(8_000, 3)).isEmpty())
        assertEquals(1, three.single().clean)
        assertTrue("far apart", times("brake-taps", taps(12_000, 4)).isEmpty())
        assertTrue("creeping", times("brake-taps", taps(8_000, 4, kmh = 3f)).isEmpty())
        unknown("brake-taps", taps(8_000, 4), { copy(brake = null) }, { copy(kmh = null) })
    }

    // stops and starts

    /** From 30 km/h to a stop at 5 s, losing [last] km/h in its last second, ending with [jolt]. */
    private fun stop(last: Float, jolt: Float? = 0.4f, from: Float = 30f) = moments(0, 10_000) {
        val kmh = if (tMs < 4_000) from - (from - last) * tMs / 4_000f else last * (5_000 - tMs) / 1_000f
        copy(kmh = if (tMs >= 5_000) 0f else maxOf(1f, kmh), brake = true, jolt = if (tMs in 5_000..5_500) jolt else if (jolt == null) null else 0.5f)
    }

    @Test fun softStop() {
        assertEquals("told once it is a stop", listOf(7_000L), times("soft-stop", stop(4f)))
        assertTrue("too quick at the end", times("soft-stop", stop(6f)).isEmpty())
        assertTrue("a nod", times("soft-stop", stop(4f, jolt = 1.5f)).isEmpty())
        assertTrue("creeping", times("soft-stop", stop(4f, from = 10f)).isEmpty())
        assertTrue("motion not known", times("soft-stop", stop(4f, jolt = null)).isEmpty())
        unknown("soft-stop", stop(4f), { copy(kmh = null) })
    }

    @Test fun jerkyStop() {
        assertEquals(listOf(7_000L), times("jerky-stop", stop(9f)))
        assertEquals(listOf(7_000L), times("jerky-stop", stop(4f, jolt = 3.5f)))
        assertEquals("speed alone will do", listOf(7_000L), times("jerky-stop", stop(9f, jolt = null)))
        val d = detectors("jerky-stop")
        assertTrue(play(d, stop(6f, jolt = 2f)).isEmpty())
        assertEquals(1, d.single().clean)
        unknown("jerky-stop", stop(9f), { copy(kmh = null) })
    }

    @Test fun oneStopIsNeverBothSoftAndJerky() {
        for (last in 2..12) for (jolt in listOf(0f, 0.9f, 1.1f, 2.9f, 3.1f)) {
            val ds = detectors("soft-stop", "jerky-stop")
            play(ds, stop(last.toFloat(), jolt))
            assertTrue("$last $jolt", ds.sumOf { it.found } <= 1)
        }
    }

    /** Standing for 3 s, then [kmhPerS] faster every second. */
    private fun start(kmhPerS: Float) = moments(0, 30_000) { copy(kmh = maxOf(0f, (tMs - 3_000) / 1_000f * kmhPerS)) }

    @Test fun gentleAndQuickStarts() {
        assertEquals(1, times("gentle-start", start(3f)).size)
        assertTrue(times("gentle-start", start(5f)).isEmpty())
        assertTrue("creeping", times("gentle-start", start(1.2f)).isEmpty())
        assertTrue("slowed again", times("gentle-start", start(3f).map { if (it.tMs in 7_000..8_000) it.copy(kmh = 5f) else it }).isEmpty())
        assertEquals(1, times("quick-start", start(9f)).size)
        val d = detectors("quick-start")
        assertTrue(play(d, start(6f)).isEmpty())
        assertEquals(1, d.single().clean)
        // never both
        for (k in 1..12) assertTrue("$k", times("gentle-start", start(k.toFloat())).size + times("quick-start", start(k.toFloat())).size <= 1)
        unknown("gentle-start", start(3f), { copy(kmh = null) })
        unknown("quick-start", start(9f), { copy(kmh = null) })
    }

    // standing

    private fun waiting(ms: Long, coolant: Float = 20f) = moments(0, ms) { copy(kmh = 0f, rpm = 850f, coolant = coolant) }

    @Test fun coldIdle() {
        assertEquals(listOf(30_000L), times("cold-idle", waiting(90_000)))
        assertTrue("driven off in time", times("cold-idle", waiting(29_000) + moments(29_000, 80_000)).isEmpty())
        assertTrue("warm", times("cold-idle", waiting(90_000, coolant = 65f)).isEmpty())
        unknown("cold-idle", waiting(90_000), { copy(coolant = null) }, { copy(rpm = null) }, { copy(kmh = null) })
    }

    /** One wait is never told both to drive off and to switch off. */
    @Test fun coldIdleAndLongIdleNeverShareAWait() {
        fun found(ms: List<Moment>) = detectors("cold-idle", "long-idle").also { play(it, ms) }.map { it.found }
        val cold: Moment.() -> Moment = { copy(kmh = 0f, rpm = 850f, coolant = 20f) }
        assertEquals("before driving off", listOf(1, 0), found(waiting(200_000)))
        assertEquals("at a stop later on", listOf(0, 1), found(moments(0, 5_000) { copy(coolant = 20f) } + moments(5_000, 200_000, cold)))
    }

    /** [workS] seconds of hard work, [easyS] of easy driving, then a stop. */
    private fun climb(workS: Int, easyS: Int = 5): List<Moment> {
        val easy = workS * 1_000L
        val stop = easy + easyS * 1_000L
        return moments(0, stop + 5_000) { if (tMs < easy) copy(effort = 0.8f) else if (tMs < stop) this else copy(kmh = 0f, rpm = 800f) }
    }

    @Test fun turboRest() {
        assertEquals(1, times("turbo-rest", climb(30)).size)
        val d = detectors("turbo-rest")
        assertTrue("too little work", play(d, climb(15)).isEmpty())
        assertEquals(1, d.single().clean)
        assertTrue("cooled on the way", times("turbo-rest", climb(30, easyS = 60)).isEmpty())
        unknown("turbo-rest", climb(30), { copy(effort = null) }, { copy(kmh = null) })
    }

    // bends

    /** A 4 s bend at 2 s: [rate] rad/s at 40 km/h, so a sideways pull of 11 times it. */
    private fun bend(rate: Float, brakeMs: Long = 0) = moments(0, 9_000) {
        copy(turnRate = if (tMs in 2_000 until 6_000) rate else 0f, brake = tMs in 3_500 until 3_500 + brakeMs)
    }

    @Test fun fastBend() {
        assertEquals("once a bend, either way round", listOf(1, 1), listOf(0.36f, -0.36f).map { times("fast-bend", bend(it)).size })
        val d = detectors("fast-bend")
        assertTrue(play(d, bend(0.28f)).isEmpty())
        assertEquals(1, d.single().clean)
        assertTrue("the phone was picked up", times("fast-bend", bend(2f)).isEmpty())
        unknown("fast-bend", bend(0.36f), { copy(turnRate = null) }, { copy(kmh = null) })
    }

    @Test fun brakeInBend() {
        assertEquals(1, times("brake-in-bend", bend(0.25f, brakeMs = 1_000)).size)
        assertTrue("a touch", times("brake-in-bend", bend(0.25f, brakeMs = 300)).isEmpty())
        assertTrue("hardly a bend", times("brake-in-bend", bend(0.12f, brakeMs = 1_000)).isEmpty())
        unknown("brake-in-bend", bend(0.25f, brakeMs = 1_000), { copy(turnRate = null) }, { copy(kmh = null) }, { copy(brake = null) })
    }

    // the whole drive

    @Test fun cleanStretch() {
        val ten = 600_000L
        val d = detectors("clean-stretch")
        val found = play(d, moments(0, ten + 25_000))
        assertEquals("given again while it lasts", listOf(ten, ten + 10_000, ten + 20_000), found.map { it.tMs })
        assertEquals("counted once", 1, d.single().found)
        assertTrue("too short", times("clean-stretch", moments(0, ten)).isEmpty())
        assertTrue("standing is not driving", times("clean-stretch", moments(0, ten + 25_000) { if (tMs < 60_000) copy(kmh = 0f) else this }).isEmpty())
        unknown("clean-stretch", moments(0, ten + 25_000), { copy(kmh = null) })
    }

    /** A fault starts the ten minutes again; something good does not. */
    @Test fun onlyAFaultBreaksACleanStretch() {
        val drive = moments(0, 700_000) { copy(kmh = 50f, pedal = if (tMs in 300_000 until 304_000) 0f else 20f) }
        val good = detectors("steady-speed", "coasting", "clean-stretch")
        assertEquals(600_000L, play(good, drive).first().tMs)
        assertTrue(good.dropLast(1).all { it.found > 0 })
        val neutral = drive.map { if (it.pedal == 0f) it.copy(rpm = 780f) else it }
        assertTrue(play(detectors("coasting-neutral", "clean-stretch"), neutral).isEmpty())
        // what waits for the summary is a fault too
        val bend = drive.map { if (it.tMs in 300_000 until 304_000) it.copy(turnRate = 0.4f) else it }
        assertTrue(play(detectors("fast-bend", "clean-stretch"), bend).isEmpty())
    }

    /** [presses] of the clutch at speed, the first [long] of them held too long. */
    private fun riding(presses: Int, long: Int) = moments(0, presses * 10_000L) {
        val n = tMs / 10_000
        copy(clutch = tMs % 10_000 in 1_000 until if (n < long) 6_000 else 1_800)
    }

    private fun better(ms: List<Moment>, last: Map<String, Tally>): List<Finding> =
        play(detectors("riding-clutch", "better-than-last").onEach { if (it is BetterThanLast) it.last = last }, ms)

    @Test fun betterThanLast() {
        val was = mapOf("riding-clutch" to Tally(20, 10))
        val f = better(riding(12, 1), was)
        // from the tenth chance on, at each clean one, until it is said
        assertEquals(3, f.size)
        assertEquals("clutch work", f.first().habit)
        assertTrue("too few chances yet", better(riding(9, 0), was).isEmpty())
        assertTrue("too few last time", better(riding(12, 0), mapOf("riding-clutch" to Tally(9, 9))).isEmpty())
        assertTrue("not clearly", better(riding(12, 4), was).isEmpty())
        assertTrue("no last drive", better(riding(12, 0), emptyMap()).isEmpty())
        assertTrue("clutch not known", better(riding(12, 0).map { it.copy(clutch = null) }, was).isEmpty())
    }

    @Test fun resetClearsEverything() {
        for (r in book.rules) {
            val d = detectorFor(r)
            play(listOf(detectorFor(book.rules.single { it.id == "rough-shift" }), d), changeUp() + lift(5_000).map { it.copy(tMs = it.tMs + 8_000) })
            d.reset()
            assertEquals(r.id, listOf(0, 0, 0), listOf(d.chances, d.found, d.clean))
        }
    }
}
