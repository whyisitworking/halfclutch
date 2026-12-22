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
        for (m in ms) { recent.add(m); ds.hear(m, recent, clean = { _, _ -> }, found = { found += it }) }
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
        // told a second and a half after the clutch is up, once it is known not to be rough and where it landed
        assertEquals(listOf(6_300L), play(detectors(*shift), changeUp()).map { it.tMs })
        for (miss in listOf(changeUp(rpm = 1_550f, after = 1_300f), changeUp(rpm = 2_600f), changeUp(heldMs = 1_700), changeUp(rpm = 2_400f, after = 1_900f))) {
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
        assertEquals(listOf(7_000L), times("jerky-stop", stop(9f, jolt = 3.5f)))
        val d = detectors("jerky-stop")
        assertTrue(play(d, stop(6f, jolt = 2f)).isEmpty())
        assertEquals(1, d.single().clean)
        unknown("jerky-stop", stop(9f, jolt = 3.5f), { copy(kmh = null) })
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
        play(detectors("riding-clutch", "better-than-last").onEach { if (it is BetterThanLast) it.compare(last) }, ms)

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

    // the independent review of 22 December 2026

    /** A roll out of gear cannot be told from one in a low gear by the revs alone, so nothing is said of either. */
    @Test fun revsNearIdleSayNothingAboutTheGear() {
        for (kmh in listOf(20f, 25f, 30f, 39f)) for (rpm in listOf(790f, 850f, 1_000f)) {
            val roll = lift(5_000, rpm = rpm).map { it.copy(kmh = kmh) }
            assertTrue("$kmh $rpm", times("early-lift", roll).isEmpty())
            val off = moments(0, 9_000) { copy(kmh = kmh, rpm = rpm, pedal = if (tMs in 2_000 until 6_000) 0f else 20f) }
            assertTrue("$kmh $rpm", times("coasting", off).isEmpty())
            val d = detectors("coasting-neutral")
            assertTrue("$kmh $rpm", play(d, off).isEmpty())
            assertEquals("$kmh $rpm", 0, d.single().chances)
        }
    }

    @Test fun aTallTopGearIsNotNeutral() {
        // 18 rpm for each km/h
        for (kmh in listOf(50f, 60f, 80f)) {
            val off = moments(0, 9_000) { copy(kmh = kmh, rpm = 18 * kmh, pedal = if (tMs in 2_000 until 7_000) 0f else 20f) }
            assertTrue("$kmh", times("coasting-neutral", off).isEmpty())
        }
    }

    /** Losing 9 km/h over 4 s with the accelerator at [pedal] and the engine at [effort]. */
    private fun losing(pedal: Float, effort: Float?) = moments(0, 9_000) { copy(kmh = 60f - (tMs - 3_000).coerceIn(0, 4_000) / 444f, pedal = pedal, effort = effort) }

    @Test fun slowingOnAClimbIsNoSlowingOnPower() {
        assertEquals(1, times("slowing-on-power", losing(10f, 0.2f)).size)
        for ((pedal, effort) in listOf(50f to 0.9f, 50f to 0.2f, 10f to 0.9f, 10f to null)) {
            val d = detectors("slowing-on-power")
            assertTrue("$pedal $effort", play(d, losing(pedal, effort)).isEmpty())
            assertEquals("$pedal $effort", 0, d.single().chances)
        }
    }

    @Test fun aChangeUpInAHurryIsNoChanceForALateOne() {
        for (ms in listOf(changeUp(rpm = 2_700f, pedal = 60f), changeUp().map { it.copy(pedal = null) })) {
            val d = detectors("rough-shift", "late-upshift")
            assertTrue(play(d, ms).isEmpty())
            assertEquals(0, d.last().chances)
        }
    }

    /** The clutch down and up again in the same gear is no change up at all. */
    @Test fun theRevsMustFallToAHigherGear() {
        for (id in listOf("good-change", "late-upshift")) for (rpm in listOf(2_000f, 2_700f)) {
            val d = detectors("rough-shift", id)
            assertTrue("$id $rpm", play(d, changeUp(rpm = rpm).map { if (it.tMs >= 4_000) it.copy(rpm = rpm * it.kmh!! / 30f) else it }).isEmpty())
            assertEquals("$id $rpm", 0, d.last().chances)
        }
    }

    /** A blip of the speed after standing, as the car rocks, does not make a second, softer stop. */
    @Test fun aStopIsJudgedFromItsFirstStandstill() {
        fun rocks(kmh: Float) = stop(9f, jolt = 3.5f).map { if (it.tMs in 5_800..6_300) it.copy(kmh = kmh) else it }
        assertEquals(listOf(7_000L), times("jerky-stop", rocks(2f)))
        for (id in listOf("jerky-stop", "soft-stop")) {
            val d = detectors(id)
            play(d, rocks(2f) + moments(10_000, 20_000) { copy(kmh = if (tMs < 13_000) 4f else 0f) })
            assertEquals("$id: creeping on is the same stop", 1, d.single().chances)
        }
        assertTrue("past 5 km/h it has moved on", times("jerky-stop", rocks(6f)).isEmpty())
    }

    @Test fun aJerkNeedsBothTheSpeedLossAndTheJolt() {
        assertEquals(1, times("jerky-stop", stop(9f, jolt = 3.5f)).size)
        assertTrue("the phone was picked up", times("jerky-stop", stop(3f, jolt = 8f)).isEmpty())
        assertTrue("nobody nodded", times("jerky-stop", stop(9f, jolt = 1f)).isEmpty())
        for (id in listOf("jerky-stop", "soft-stop")) {
            val d = detectors(id)
            assertTrue(play(d, stop(4f, jolt = null)).isEmpty())
            assertEquals("$id: motion not known is no chance", 0, d.single().chances)
        }
    }

    @Test fun noPraiseForAHighSpeed() {
        assertEquals(1, times("steady-speed", moments(0, 30_000) { copy(kmh = 79f, pedal = 20f) }).size)
        assertTrue(times("steady-speed", moments(0, 30_000) { copy(kmh = 81f, pedal = 20f) }).isEmpty())
        assertTrue(times("clean-stretch", moments(0, 700_000) { copy(kmh = if (tMs in 300_000 until 301_000) 95f else 70f) }).isEmpty())
    }

    @Test fun noSteadySpeedThroughAFlaggedBend() {
        val bend = moments(0, 30_000) { copy(kmh = 50f, pedal = 20f, turnRate = if (tMs in 8_000 until 12_000) 0.3f else 0f) }
        assertEquals(1, times("steady-speed", bend).size)
        val ds = detectors("steady-speed", "fast-bend", "steady-speed").drop(1)
        assertTrue(play(ds, bend).isEmpty())
        assertEquals(1, ds.first().found)
    }

    @Test fun onlyTimeWithEverythingKnownIsClean() {
        val hides = listOf<Moment.() -> Moment>({ copy(rpm = null) }, { copy(pedal = null) }, { copy(clutch = null) }, { copy(brake = null) }, { copy(kmh = null) })
        for (h in hides) {
            val drive = moments(0, 650_000).map { m -> if (m.tMs in 100_000 until 200_000) h(m) else m }
            assertTrue(times("clean-stretch", drive).isEmpty())
            assertEquals(1, times("clean-stretch", drive + moments(650_000, 705_000)).size)
        }
    }

    @Test fun standingRemarksNeedARunningEngine() {
        assertTrue(times("turbo-rest", climb(30).map { if (it.kmh == 0f) it.copy(rpm = 0f) else it }).isEmpty())
        assertTrue(times("cold-idle", waiting(90_000).map { it.copy(rpm = 0f) }).isEmpty())
        assertTrue(times("long-idle", (moments(0, 5_000) + moments(5_000, 200_000) { copy(kmh = 0f, rpm = 0f) })).isEmpty())
    }

    /** Everything above in turn, so that each detector is caught in the middle of something at some cut. */
    private fun everything(): List<Moment> {
        val parts = listOf(
            waiting(35_000), changeUp(rpm = 2_700f), changeUp(after = 1_900f), changeUp(), lift(4_000), lift(5_000), moments(0, 7_000) { copy(kmh = 50f, rpm = 790f) },
            moments(0, 22_000) { copy(kmh = 50f, pedal = 20f + if (tMs / 2_000 % 2 == 0L) 20f else 0f) }, moments(0, 22_000) { copy(kmh = 50f, pedal = 20f) },
            bend(0.36f, brakeMs = 1_000), climb(30), waiting(3_000), start(3f).take(120), stop(9f, jolt = 3.5f), waiting(3_000), start(9f).take(80), stop(4f),
            riding(3, 2), moments(0, 9_000) { copy(pedal = 30f, clutch = tMs in 6_000 until 8_500) }, losing(10f, 0.2f), moments(0, 30_000) { copy(kmh = 30f, brake = tMs / 1_000 % 6 == 0L) },
            moments(0, 5_000) { copy(rpm = 1_000f, effort = 0.9f, coolant = 30f) }, moments(0, 5_000) { copy(rpm = 3_000f, coolant = 30f) }, moments(0, 2_000) { copy(pedal = if (tMs < 1_000) 0f else 80f) },
            moments(0, 2_000), moments(0, 80_000) { copy(kmh = 0f, rpm = 800f, clutch = tMs < 9_000) },
        )
        var from = 0L
        return parts.flatMap { p -> p.map { it.copy(tMs = it.tMs + from) }.also { from += p.last().tMs + 100 } }
    }

    private fun tallies(ds: List<Detector>) = ds.map { listOf(it.rule.id, it.chances, it.found, it.clean, it.evidence) }

    /** Wherever a drive is cut, after a reset the detectors judge the next one just as new ones would. */
    @Test fun resetClearsEverything() {
        val drive = everything()
        val fresh = book.rules.map(::detectorFor)
        play(fresh, drive)
        val idle = fresh.filter { it.chances == 0 }.map { it.rule.id }
        assertEquals("only what needs a long drive, or a last one, is untouched", listOf("clean-stretch", "better-than-last"), idle)
        for (cut in 0..drive.size step 97) {
            val used = book.rules.map(::detectorFor)
            play(used, drive.take(cut))
            used.forEach(Detector::reset)
            assertTrue(used.all { it.chances + it.found + it.clean == 0 })
            play(used, drive)
            assertEquals("cut at $cut", tallies(fresh), tallies(used))
        }
    }

    @Test fun resetForgetsTheCleanMinutes() {
        val d = detectors("clean-stretch")
        play(d, moments(0, 500_000))
        d.single().reset()
        assertTrue(play(d, moments(500_000, 1_000_000)).isEmpty())
    }

    /** A fault of the habit is no time to say it is better: nothing for a minute after one. */
    @Test fun notBetterRightAfterAFault() {
        // the twelfth of fifteen presses is long, released at 116 s
        val ms = moments(0, 200_000) { val n = tMs / 10_000; copy(clutch = tMs % 10_000 in 1_000 until if (n == 11L) 6_000 else 1_800) }
        val was = mapOf("riding-clutch" to Tally(20, 15))
        val times = better(ms, was).map { it.tMs }
        assertTrue("$times", times.any { it < 116_000 } && times.any { it >= 176_000 })
        assertTrue("$times", times.none { it in 116_000 until 176_000 })
    }

    // what a clean chance shows, for the praise a mended habit earns

    /** The clean chances of [id] over [ms], and how many of them show the habit done right. */
    private fun shown(id: String, ms: List<Moment>): Pair<Int, Int> = detectors(id).also { play(it, ms) }.single().let { it.clean to it.shown }

    @Test fun onlyALiftBeforeBrakingAtSpeedShowsEasingOff() {
        assertEquals(1 to 1, shown("accel-then-brake", lift(5_000)))
        assertEquals("parked", 3 to 0, shown("accel-then-brake", moments(0, 9_000) { copy(kmh = 0f, brake = tMs / 1_500 % 2 == 1L) }))
        assertEquals("creeping", 1 to 0, shown("accel-then-brake", lift(5_000).map { it.copy(kmh = 4f) }))
        assertEquals("speed not known", 1 to 0, shown("accel-then-brake", lift(5_000).map { it.copy(kmh = null) }))
        // the brake let go and pressed again: only the first had a lift before it
        assertEquals(2 to 1, shown("accel-then-brake", lift(5_000).map { if (it.tMs in 6_000..7_000) it.copy(brake = false) else it }))
    }

    @Test fun onlyALiftFromFarDownShowsAGentleLift() {
        fun ease(from: Float) = moments(0, 6_000) { copy(pedal = (from * (1 - (tMs - 2_000) / 1_000f)).coerceIn(0f, from)) }
        assertEquals(1 to 1, shown("sudden-lift", ease(50f)))
        assertEquals("hardly pressed", 1 to 0, shown("sudden-lift", ease(15f)))
    }

    @Test fun onlyAFootOffTheAcceleratorShowsSlowingWithoutIt() {
        assertEquals(1 to 1, shown("slowing-on-power", losing(0f, 0f)))
        // pressed again just before it is judged
        val again = losing(0f, 0f).map { if (it.tMs >= 4_500) it.copy(pedal = 10f) else it }
        assertEquals(1 to 0, shown("slowing-on-power", again))
    }

    @Test fun onlyAClutchLetUpShowsAWaitWithoutIt() {
        fun wait(up: Boolean) = moments(0, 3_000) + moments(3_000, 8_500) { copy(kmh = 0f, rpm = 800f, clutch = !up && tMs >= 3_600) } + moments(8_500, 10_000) { copy(clutch = true) }
        assertEquals(1 to 1, shown("clutch-waiting", wait(up = true)))
        assertEquals("off again before it counts as holding", 1 to 0, shown("clutch-waiting", wait(up = false)))
    }

    /** A clutch pressed again at once leaves the change before it half judged. */
    @Test fun onlyAChangeSeenToItsEndShowsASmoothOne() {
        assertEquals(1 to 1, shown("rough-shift", changeUp()))
        val twice = changeUp().map { if (it.tMs in 5_000..5_600) it.copy(clutch = true) else it }
        assertEquals(1, shown("rough-shift", twice).let { it.first - it.second })
    }

    // where a change up lands

    /** A change up from [rpm] that lands at [after], with the accelerator at [pedal] from the clutch coming up. */
    private fun landing(after: Float, pedal: Float?, rpm: Float = 1_800f) = changeUp(rpm = rpm).map {
        if (it.tMs <= 4_000) it else it.copy(rpm = after, pedal = if (it.tMs < 4_800) 0f else pedal)
    }

    /** Begun in the easy band but landing so low, with the accelerator down, that the engine labours: nothing to praise. */
    @Test fun aChangeUpThatLandsLowIsNotGood() {
        fun good(ms: List<Moment>) = detectors("rough-shift", "good-change").also { play(it, ms) }.last()
        assertEquals(1, good(landing(1_300f, 35f)).found)
        assertEquals("low revs on a light accelerator are fine", 1, good(landing(1_150f, 15f)).found)
        val low = good(landing(1_150f, 25f))
        assertEquals(listOf(1, 0, 1), listOf(low.chances, low.found, low.clean))
        assertEquals("before the revs have settled it is no landing", 1, good(landing(1_300f, 35f).map { if (it.tMs in 4_800..5_000) it.copy(rpm = 1_150f) else it }).found)
        assertEquals("pressed only a second later", 0, good(landing(1_150f, 10f).map { if (it.tMs >= 5_900) it.copy(pedal = 40f) else it }).found)
    }

    @Test fun aLandingNotSeenIsNoPraise() {
        fun good(ms: List<Moment>) = detectors("rough-shift", "good-change").also { play(it, ms) }.last()
        for (hide in listOf<Moment.() -> Moment>({ copy(pedal = null) }, { copy(rpm = null) }, { copy(clutch = true) }, { copy(clutch = null) })) {
            val d = good(landing(1_300f, 35f).map { m -> if (m.tMs in 5_800..5_900) hide(m) else m })
            assertEquals(listOf(0, 0), listOf(d.found, d.chances))
        }
    }
}
