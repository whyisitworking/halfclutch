package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectorsTest {
    private val book = RuleBook.load()

    private fun detector(id: String) = detectorFor(book.rules.single { it.id == id })

    /** A warm engine idling, standing, no pedal touched. Every signal known. */
    private fun still(t: Long) = Moment(
        tMs = t, rpm = 800f, kmh = 0f, effort = 0.1f, pedal = 0f, coolant = 85f,
        clutch = false, brake = false, turning = false, jolt = 0f,
    )

    /** One moment every [stepMs] from [fromMs] up to (not including) [toMs], each shaped by [shape]. */
    private fun moments(fromMs: Long, toMs: Long, stepMs: Long = 100, shape: Moment.() -> Moment = { this }) =
        (fromMs until toMs step stepMs).map { still(it).shape() }

    /** Plays [ms] through [d] as the coach will: each moment goes into [Recent] first. */
    private fun play(d: Detector, ms: List<Moment>): List<Finding> {
        val recent = Recent()
        return ms.mapNotNull { recent.add(it); d.step(it, recent) }
    }

    /** Driving at [kmh] for 3 s, then standing from 3,000 ms until [toMs]. */
    private fun driveThenStand(toMs: Long, kmh: Float = 30f, standing: Moment.() -> Moment = { this }) =
        moments(0, 3_000) { copy(kmh = kmh, rpm = 1_800f) } + moments(3_000, toMs, shape = standing)

    // 1
    @Test fun clutchWaiting() {
        val held = driveThenStand(12_000) { if (tMs < 8_100) copy(clutch = true) else this }
        val d = detector("clutch-waiting")
        assertEquals(listOf(Finding("clutch-waiting", 8_000)), play(d, held))
        assertEquals(1, d.chances)

        val brief = driveThenStand(12_000) { if (tMs < 7_900) copy(clutch = true) else this }
        val e = detector("clutch-waiting")
        assertTrue(play(e, brief).isEmpty())
        assertEquals(1, e.chances)
    }

    @Test fun shortStopIsNoChanceToWait() {
        val d = detector("clutch-waiting")
        // standing 3 s, then away again
        val ms = driveThenStand(6_000) { copy(clutch = true) } + moments(6_000, 8_000) { copy(kmh = 20f, rpm = 1_800f) }
        assertTrue(play(d, ms).isEmpty())
        assertEquals(0, d.chances)
    }

    // 2
    @Test fun ridingClutch() {
        val d = detector("riding-clutch")
        val coasting = moments(0, 8_000) {
            copy(kmh = 40f, rpm = 1_600f, clutch = tMs in 1_000 until 4_500)
        }
        assertEquals(listOf(Finding("riding-clutch", 4_500)), play(d, coasting))
        assertEquals(1, d.chances)

        // a quick gear change is a chance that went well
        val e = detector("riding-clutch")
        assertTrue(play(e, moments(0, 3_000) { copy(kmh = 40f, clutch = tMs in 1_000 until 1_500) }).isEmpty())
        assertEquals(1, e.chances)
    }

    @Test fun ridingClutchIntoAStopIsNotRiding() {
        val d = detector("riding-clutch")
        // clutch down at 40 km/h, slowing 10 km/h a second to a stop, clutch held until 7 s
        val stopping = moments(0, 9_000) {
            copy(kmh = (40f - 10f * (tMs - 1_000).coerceAtLeast(0) / 1_000f).coerceAtLeast(0f), clutch = tMs in 1_000 until 7_000)
        }
        assertTrue(play(d, stopping).isEmpty())
        assertEquals(0, d.chances)

        // held 10 s while slowing from 25 km/h to a stop
        val e = detector("riding-clutch")
        val long = moments(0, 14_000) {
            copy(kmh = (25f - 3f * (tMs - 1_000).coerceAtLeast(0) / 1_000f).coerceAtLeast(0f), clutch = tMs in 1_000 until 11_000)
        }
        assertTrue(play(e, long).isEmpty())
        assertEquals(0, e.chances)
    }

    // 3
    @Test fun slippingClutch() {
        val d = detector("slipping-clutch")
        val ms = moments(0, 1_000) +
            // pulling away: clutch and accelerator together for 3 s
            moments(1_000, 10_000) { copy(kmh = 2f + tMs / 1_000f, clutch = tMs < 4_000, pedal = 20f) } +
            // at speed: together for 2.5 s
            moments(10_000, 14_000) { copy(kmh = 30f, clutch = tMs in 11_000 until 13_500, pedal = 20f) }
        assertEquals(listOf(Finding("slipping-clutch", 13_100)), play(d, ms))
        assertEquals(1, d.chances)
    }

    // 4
    @Test fun straining() {
        val d = detector("straining")
        assertEquals(
            listOf(Finding("straining", 1_000)),
            play(d, moments(0, 1_500) { copy(kmh = 20f, rpm = 1_100f, effort = 0.8f) }),
        )
        assertEquals(1, d.chances)

        val e = detector("straining")
        assertTrue(play(e, moments(0, 1_500) { copy(kmh = 20f, rpm = 1_250f, effort = 0.8f) }).isEmpty())
        assertEquals(1, e.chances)
    }

    // 5
    @Test fun coldRevs() {
        val d = detector("cold-revs")
        assertEquals(
            listOf(Finding("cold-revs", 1_000)),
            play(d, moments(0, 1_500) { copy(coolant = 50f, rpm = 3_000f, kmh = 40f) }),
        )
        assertEquals(1, d.chances)

        val e = detector("cold-revs")
        assertTrue(play(e, moments(0, 1_500) { copy(coolant = 71f, rpm = 3_000f, kmh = 40f) }).isEmpty())
        assertEquals(0, e.chances)
    }

    // 6
    /** Slowing from 40 km/h at 5 km/h a second, standing from about 8 s; the clutch goes down at [clutchKmh]. */
    private fun slowingToStop(clutchKmh: Float) = moments(0, 12_000) {
        val kmh = (40f - 5f * tMs / 1_000f).coerceAtLeast(0f)
        copy(kmh = kmh, clutch = kmh <= clutchKmh)
    }

    @Test fun earlyClutch() {
        val d = detector("early-clutch")
        // under 1 km/h from 7,900 ms, so a stop from 9,900 ms
        assertEquals(listOf(Finding("early-clutch", 9_900)), play(d, slowingToStop(25f)))
        assertEquals(1, d.chances)

        val e = detector("early-clutch")
        assertTrue(play(e, slowingToStop(19f)).isEmpty())
        assertEquals(1, e.chances)
    }

    // 7
    private fun liftThenBrake(brakeAtMs: Long) = moments(0, 4_000) {
        copy(kmh = 40f, pedal = if (tMs < 1_000) 20f else 0f, brake = tMs >= brakeAtMs)
    }

    @Test fun accelThenBrake() {
        val d = detector("accel-then-brake")
        assertEquals(listOf(Finding("accel-then-brake", 2_400)), play(d, liftThenBrake(2_400)))
        assertEquals(1, d.chances)

        val e = detector("accel-then-brake")
        assertTrue(play(e, liftThenBrake(2_600)).isEmpty())
        assertEquals(1, e.chances)
    }

    // 8
    /** 60 km/h, then from 1,000 ms speed falls at [ms2]. The brake is not known. */
    private fun braking(ms2: Float) = moments(0, 4_000) {
        val s = (tMs - 1_000).coerceAtLeast(0) / 1_000f
        copy(kmh = 60f - ms2 * 3.6f * s, brake = null)
    }

    @Test fun hardBraking() {
        val d = detector("hard-braking")
        assertEquals(listOf(Finding("hard-braking", 2_000)), play(d, braking(3.2f)))
        assertEquals(1, d.chances)

        val e = detector("hard-braking")
        assertTrue(play(e, braking(2.9f)).isEmpty())
        assertEquals(1, e.chances)
    }

    @Test fun hardBrakingEpisodes() {
        val d = detector("hard-braking")
        // 50 km/h, eases off to 42 and back up (not 10 km/h: no chance), then slows from 50 to a stand (one chance)
        val speeds = listOf(50f, 46f, 42f, 46f, 50f, 50f, 45f, 40f, 35f, 30f, 25f, 20f, 15f, 10f, 5f, 0f, 0f)
        val ms = speeds.mapIndexed { i, kmh -> still(i * 1_000L).copy(kmh = kmh) }
        assertTrue(play(d, ms).isEmpty())
        assertEquals(1, d.chances)

        // a slowdown that starts under 15 km/h is not a chance
        val e = detector("hard-braking")
        play(e, listOf(14f, 10f, 5f, 2f, 0f).mapIndexed { i, kmh -> still(i * 1_000L).copy(kmh = kmh) })
        assertEquals(0, e.chances)
    }

    // 9
    /** Speeding up; an upshift with the clutch down at 2,500 rpm, up at 3,000 ms at 1,600 rpm, then [after] rpm. */
    private fun upshift(after: Float, jolt: Float? = null) = moments(0, 5_000) {
        val rpm = when {
            tMs <= 2_500 -> 2_500f
            tMs < 3_200 -> 1_600f
            else -> after
        }
        copy(kmh = 20f + tMs / 1_000f, rpm = rpm, clutch = tMs in 2_500 until 3_000, jolt = jolt)
    }

    @Test fun roughShiftWithoutMotion() {
        val d = detector("rough-shift")
        assertEquals(listOf(Finding("rough-shift", 3_200)), play(d, upshift(1_950f)))
        assertEquals(1, d.chances)
        assertEquals(mapOf("upshifts" to 1f, "medianUpshiftRpm" to 2_500f), d.evidence)

        val e = detector("rough-shift")
        assertTrue(play(e, upshift(1_850f)).isEmpty())
        assertEquals(1, e.chances)
    }

    @Test fun roughShiftByJolt() {
        val d = detector("rough-shift")
        val ms = upshift(1_700f).map { if (it.tMs == 3_300L) it.copy(jolt = 3f) else it.copy(jolt = 0.5f) }
        assertEquals(listOf(Finding("rough-shift", 3_300)), play(d, ms))
    }

    @Test fun noUpshiftsNoMedian() {
        val d = detector("rough-shift")
        play(d, moments(0, 3_000))
        assertEquals(mapOf("upshifts" to 0f), d.evidence)
    }

    // 10
    @Test fun longIdle() {
        val d = detector("long-idle")
        // standing from 3,000 ms; more than 60 s at 63,100 ms
        assertEquals(listOf(Finding("long-idle", 63_100)), play(d, driveThenStand(64_000)))
        assertEquals(1, d.chances)

        val e = detector("long-idle")
        assertTrue(play(e, driveThenStand(62_000)).isEmpty())
        assertEquals(1, e.chances)
    }

    @Test fun nullSignalCountsNothing() {
        val unknown = Moment(0, null, null, null, null, null, null, null, null, null)
        for (rule in book.rules) {
            val d = detectorFor(rule)
            val recent = Recent()
            for (t in 0L until 70_000L step 100) {
                val m = unknown.copy(tMs = t)
                recent.add(m)
                assertNull(rule.id, d.step(m, recent))
            }
            assertEquals(rule.id, 0, d.chances)
        }
        // a held clutch at a stop, with the engine speed unknown
        val d = detector("clutch-waiting")
        assertTrue(play(d, driveThenStand(12_000) { copy(clutch = true, rpm = null) }).isEmpty())
        assertEquals(0, d.chances)
    }

    @Test fun resetForgetsTheDrive() {
        val d = detector("long-idle")
        play(d, driveThenStand(64_000))
        d.reset()
        assertEquals(0, d.chances)
        assertEquals(0, d.found)
    }

    @Test fun resetLetsTheSameFindingHappenAgain() {
        val slipping = moments(0, 1_000) +
            moments(1_000, 10_000) { copy(kmh = 2f + tMs / 1_000f, clutch = tMs < 4_000, pedal = 20f) } +
            moments(10_000, 14_000) { copy(kmh = 30f, clutch = tMs in 11_000 until 13_500, pedal = 20f) }
        val cases = mapOf(
            "clutch-waiting" to (driveThenStand(12_000) { if (tMs < 8_100) copy(clutch = true) else this } to 8_000L),
            "slipping-clutch" to (slipping to 13_100L),
            "long-idle" to (driveThenStand(64_000) to 63_100L),
            "straining" to (moments(0, 1_500) { copy(kmh = 20f, rpm = 1_100f, effort = 0.8f) } to 1_000L),
            "cold-revs" to (moments(0, 1_500) { copy(coolant = 50f, rpm = 3_000f, kmh = 40f) } to 1_000L),
        )
        for ((id, case) in cases) {
            val (ms, at) = case
            val d = detector(id)
            assertEquals(id, listOf(Finding(id, at)), play(d, ms))
            d.reset()
            assertEquals(id, listOf(Finding(id, at)), play(d, ms))
        }
    }

    @Test fun resetDropsAHoldInProgress() {
        val slipping = moments(0, 1_000) +
            moments(1_000, 14_000) { copy(kmh = 30f, clutch = tMs in 11_000 until 13_500, pedal = 20f) }
        val cases = mapOf(
            "slipping-clutch" to (slipping to 12_000L),
            "straining" to (moments(0, 1_500) { copy(kmh = 20f, rpm = 1_100f, effort = 0.8f) } to 500L),
            "cold-revs" to (moments(0, 1_500) { copy(coolant = 50f, rpm = 3_000f, kmh = 40f) } to 500L),
        )
        for ((id, case) in cases) {
            val (ms, at) = case
            // as it is, the hold that began before [at] is long enough to find
            assertEquals(id, 1, play(detector(id), ms).size)
            // reset in the middle: the hold begins again, and the rest is too short
            val d = detector(id)
            val recent = Recent()
            val found = ms.mapNotNull { m ->
                if (m.tMs == at) d.reset()
                recent.add(m)
                d.step(m, recent)
            }
            assertTrue(id, found.isEmpty())
        }
    }

    @Test fun unknownRuleThrows() {
        val rule = book.rules.first().copy(id = "no-such-rule")
        val thrown = runCatching { detectorFor(rule) }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
    }

    @Test fun recentLooksBack() {
        val recent = Recent(spanMs = 1_000)
        moments(0, 3_000) { copy(kmh = if (tMs < 2_000) tMs / 100f else 0f) }.forEach(recent::add)
        assertNull(recent.at(1_000))
        assertEquals(2_500L, recent.at(2_550)!!.tMs)
        assertEquals(2_000L, recent.standingSinceMs)
    }
}
