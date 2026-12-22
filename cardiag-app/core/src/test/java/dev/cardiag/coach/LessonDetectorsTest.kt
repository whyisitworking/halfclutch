package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonDetectorsTest {
    private val book = RuleBook.load()

    private fun detector(id: String) = detectorFor(book.rules.single { it.id == id })

    /** A warm engine, driving at 40 km/h, pedal off, clutch up, brake off. Every signal known. */
    private fun cruising(t: Long) = Moment(
        tMs = t, rpm = 2_000f, kmh = 40f, effort = 0.1f, pedal = 0f, coolant = 85f,
        clutch = false, brake = false, turning = false, jolt = 0f,
    )

    private fun moments(fromMs: Long, toMs: Long, shape: Moment.() -> Moment = { this }) =
        (fromMs until toMs step 100).map { cruising(it).shape() }

    private fun play(d: Detector, ms: List<Moment>): List<Finding> {
        val recent = Recent()
        return ms.mapNotNull { recent.add(it); d.step(it, recent) }
    }

    /** Pedal [from] up to [to] linearly over [riseMs] starting at [startMs], [from] before and [to] after. */
    private fun ramp(from: Float, to: Float, startMs: Long, riseMs: Long, endMs: Long) = moments(0, endMs) {
        copy(pedal = from + (to - from) * ((tMs - startMs).coerceIn(0, riseMs) / riseMs.toFloat()))
    }

    @Test fun pedalJab() {
        val d = detector("pedal-jab")
        assertEquals(listOf(Finding("pedal-jab", 1_300)), play(d, ramp(5f, 45f, 1_000, 300, 3_000)))
        assertEquals(1, d.chances)

        val slow = detector("pedal-jab")
        assertTrue(play(slow, ramp(5f, 45f, 1_000, 2_000, 4_000)).isEmpty())
        assertEquals(1, slow.chances)
    }

    /** A press opens its chance; it is clean only once its window passed with no jab, and a jab is never clean. */
    @Test fun pedalJabChanceClosesAfterItsWindow() {
        val d = detector("pedal-jab")
        val recent = Recent()
        fun at(t: Long, pedal: Float) = cruising(t).copy(pedal = pedal).also { recent.add(it) }
        d.step(at(0, 0f), recent)
        assertNull(d.step(at(100, 20f), recent)) // the press: a chance, not yet decided
        assertEquals(1, d.chances)
        assertEquals(0, d.clean)
        assertEquals(Finding("pedal-jab", 200), d.step(at(200, 60f), recent)) // the jab, a step later
        d.step(at(1_000, 60f), recent)
        assertEquals(0, d.clean)

        d.step(at(2_000, 0f), recent)
        d.step(at(2_100, 20f), recent)
        d.step(at(2_200, 20f), recent)
        assertEquals(0, d.clean)
        d.step(at(2_500, 30f), recent) // past the 0.3 s window: a gentle press
        assertEquals(1, d.clean)
        assertEquals(2, d.chances)
        assertEquals(1, d.found)
    }

    @Test fun pedalJabEachPressIsAChance() {
        val d = detector("pedal-jab")
        val twice = moments(0, 6_000) { copy(pedal = if (tMs in 1_000 until 2_000 || tMs in 4_000 until 5_000) 30f else 0f) }
        play(d, twice)
        assertEquals(2, d.chances)
    }

    @Test fun suddenLift() {
        val d = detector("sudden-lift")
        val fast = moments(0, 3_000) { copy(pedal = if (tMs < 1_000) 50f else 0f) }
        assertEquals(listOf(Finding("sudden-lift", 1_000)), play(d, fast))
        assertEquals(1, d.chances)

        val slow = detector("sudden-lift")
        val easy = moments(0, 4_000) { copy(pedal = (50f - 50f * (tMs - 1_000).coerceIn(0, 1_800) / 1_800f)) }
        assertTrue(play(slow, easy).isEmpty())
        assertEquals(1, slow.chances)
    }

    @Test fun suddenLiftNeedsSpeed() {
        val d = detector("sudden-lift")
        assertTrue(play(d, moments(0, 3_000) { copy(kmh = 8f, pedal = if (tMs < 1_000) 50f else 0f) }).isEmpty())
        assertEquals(0, d.chances)
    }

    @Test fun slowingOnPower() {
        val slowing = moments(0, 8_000) { copy(kmh = 40f - 3f * (tMs / 1_000f).coerceAtMost(4f), pedal = 10f) }
        val d = detector("slowing-on-power")
        assertEquals(1, play(d, slowing).size)
        assertEquals(1, d.chances)

        val coasting = detector("slowing-on-power")
        assertTrue(play(coasting, slowing.map { it.copy(pedal = 0f) }).isEmpty())
        assertEquals(1, coasting.chances)
    }

    @Test fun slowingWithBrakeOrClutchIsClean() {
        val slowing = moments(0, 8_000) { copy(kmh = 40f - 3f * (tMs / 1_000f).coerceAtMost(4f), pedal = 10f) }
        for (shape in listOf<(Moment) -> Moment>({ it.copy(brake = true) }, { it.copy(clutch = true) })) {
            val d = detector("slowing-on-power")
            assertTrue(play(d, slowing.map(shape)).isEmpty())
            assertEquals(0, d.chances)
        }
    }

    @Test fun coldEffort() {
        val d = detector("cold-effort")
        val hard = moments(0, 3_000) { copy(coolant = 50f, effort = if (tMs >= 500) 0.8f else 0.1f) }
        assertEquals(listOf(Finding("cold-effort", 1_500)), play(d, hard))
        assertEquals(1, d.chances)

        val warm = detector("cold-effort")
        assertTrue(play(warm, moments(0, 3_000) { copy(coolant = 70f, effort = 0.9f) }).isEmpty())
        assertEquals(0, warm.chances)
    }

    @Test fun coldEffortChanceEveryThirtySeconds() {
        val d = detector("cold-effort")
        play(d, moments(0, 65_000) { copy(coolant = 50f) })
        assertEquals(3, d.chances)
        assertEquals(0, d.found)
    }
}
