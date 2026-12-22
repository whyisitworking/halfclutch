package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonReviewTest {
    private val rules = RuleBook.load().rules
    private val book = LessonBook.load()

    /** One rule's part in a drive's outcome. */
    private fun detector(id: String, chances: Int, found: Int, evidence: Map<String, Float> = emptyMap()) =
        RuleTally(rules.single { it.id == id }, chances, found, evidence)

    /** Reviews a drive of [runningMs], described as [description], that came to [tallies]. */
    private fun review(lesson: Lesson, tallies: List<RuleTally>, runningMs: Long, description: String, last: Practice?, endedAtWallMs: Long) =
        review(DriveOutcome(0L, runningMs, description, emptyList(), tallies), lesson, last, endedAtWallMs)

    private val throttle = book.lesson("throttle")!!
    private val gears = book.lesson("gears")!!
    private val clutch = book.lesson("clutch")!!

    private fun throttleReview(jabs: Int, lifts: Int, last: Practice? = null, chances: Int = 40, runningMs: Long = 10 * 60_000L) =
        review(throttle, listOf(detector("pedal-jab", chances, jabs), detector("sudden-lift", chances, lifts)), runningMs, "10 minutes", last, 5L)

    private fun practice(jabs: Float, lifts: Float) = Practice("throttle", 1L, 10, mapOf("pedal-jab" to jabs, "sudden-lift" to lifts), mapOf("pedal-jab" to 40, "sudden-lift" to 40))

    @Test fun firstPractice() {
        val (r, p) = throttleReview(jabs = 3, lifts = 0)
        assertEquals("Your first practice of this lesson; the next one is compared with it.", r.change)
        assertEquals(listOf("3 of 40", "0 of 40"), r.rows.map { it.thisDrive })
        assertEquals(listOf("—", "—"), r.rows.map { it.lastTime })
        assertEquals(Practice("throttle", 5L, 10, mapOf("pedal-jab" to 0.075f, "sudden-lift" to 0f), mapOf("pedal-jab" to 40, "sudden-lift" to 40)), p)
    }

    @Test fun betterAndWorse() {
        val last = practice(0.25f, 0f)
        val (better, _) = throttleReview(jabs = 4, lifts = 0, last = last)
        assertEquals(throttle.measures[0].better, better.change)
        assertEquals("10 of 40", better.rows[0].lastTime)
        val (worse, _) = throttleReview(jabs = 10, lifts = 8, last = practice(0.1f, 0f))
        assertEquals(throttle.measures[0].worse, worse.change)
    }

    @Test fun aboutTheSame() {
        // 0.025 is more than 20 % of 0.05 but not more than 0.05 away
        assertEquals("About the same as last time.", throttleReview(jabs = 3, lifts = 0, last = practice(0.05f, 0f)).first.change)
        // 0.52 against 0.5 is under 20 %
        assertEquals("About the same as last time.", throttleReview(jabs = 21, lifts = 0, last = practice(0.5f, 0f)).first.change)
    }

    @Test fun evidenceMeasureShowsRpm() {
        fun gearsReview(rpm: Float?, last: Practice?) = review(
            gears, listOf(detector("rough-shift", 20, 2, if (rpm == null) emptyMap() else mapOf("medianUpshiftRpm" to rpm))), 10 * 60_000L, "d", last, 5L,
        )
        val first = gearsReview(2_940f, null)
        assertEquals(listOf("2 of 20", "2,900 rpm"), first.first.rows.map { it.thisDrive })
        val kept = first.second!!
        assertEquals(2_940f, kept.values["rough-shift:medianUpshiftRpm"])
        // closer to the easy band is better: 2,940 is 440 away, 2,100 is inside
        val closer = gearsReview(2_100f, kept).first
        assertEquals("2,900 rpm", closer.rows[1].lastTime)
        assertEquals(gears.measures[1].better, closer.change)
        assertEquals(gears.measures[1].worse, gearsReview(3_400f, kept).first.change)
        // inside the band both times is the same
        val inside = gearsReview(2_000f, gearsReview(2_200f, null).second).first
        assertEquals("About the same as last time.", inside.change)
        // no upshifts: no figure, left out of the comparison
        val none = gearsReview(null, kept).first
        assertEquals("—", none.rows[1].thisDrive)
        assertEquals("About the same as last time.", none.change)
        assertFalse(gearsReview(null, null).second!!.values.containsKey("rough-shift:medianUpshiftRpm"))
    }

    @Test fun tooShortKeepsNothing() {
        val (r, p) = throttleReview(jabs = 3, lifts = 0, runningMs = 2 * 60_000L)
        assertEquals("Too few chances to judge throttle control on this drive.", r.change)
        assertNull(p)
    }

    @Test fun tooFewChancesSaysSoAndKeepsNothing() {
        val (r, p) = review(clutch, clutch.measures.map { detector(it.ruleId, 1, 0) }, 10 * 60_000L, "d", null, 5L)
        assertEquals("Too few chances to judge clutch control on this drive.", r.change)
        assertNull(p)
    }

    @Test fun nextIsTheWorstMeasure() {
        val (r, _) = throttleReview(jabs = 2, lifts = 9)
        assertEquals(throttle.measures[1].next, r.next)
    }

    @Test fun cleanDriveGetsNextWhenClean() {
        assertEquals(throttle.nextWhenClean, throttleReview(jabs = 0, lifts = 0).first.next)
    }

    @Test fun headline() {
        assertEquals("Lesson done: throttle control.", throttleReview(0, 0).first.headline())
    }

    @Test fun spokenReadsTheRows() {
        val spoken = throttleReview(jabs = 3, lifts = 0, last = practice(0.25f, 0f)).first.spoken()
        assertTrue(spoken.startsWith("Throttle control. Jabs on the accelerator: 3 of 40, last time 10 of 40."))
        assertTrue(spoken.contains(" Next time, "))
    }

    @Test fun spokenLeavesOutMissingLastTime() {
        val spoken = throttleReview(jabs = 3, lifts = 0).first.spoken()
        assertTrue(spoken.startsWith("Throttle control. Jabs on the accelerator: 3 of 40. Sudden lifts: 0 of 40."))
        assertFalse(spoken.contains("last time"))
    }

    @Test fun spokenLeavesOutRowsWithNoFigure() {
        val r = review(gears, listOf(detector("rough-shift", 20, 2)), 10 * 60_000L, "d", null, 5L).first
        assertEquals("—", r.rows[1].thisDrive)
        assertFalse(r.spoken().contains("—"))
        assertTrue(r.spoken().contains("${r.rows[0].label}: 2 of 20."))
    }

    /** The fuel lesson measures upshift revs, read from the rough-shift detector, but does not speak about gear changes. */
    @Test fun fuelMeasuresUpshiftsWithoutSpeakingOfThem() {
        val fuel = book.lesson("fuel")!!
        assertFalse("rough-shift" in fuel.rules)
        val detectors = fuel.rules.map { detector(it, 10, 0) } + detector("rough-shift", 10, 0, mapOf("medianUpshiftRpm" to 2_000f))
        val r = review(fuel, detectors, 10 * 60_000L, "d", null, 5L).first
        assertTrue(r.rows.toString(), r.rows.any { it.thisDrive == "2,000 rpm" })
    }

    @Test fun everyEvidenceMeasureHasItsEasyBand() {
        for (m in book.lessons.flatMap { it.measures }.filter { it.evidence != null }) {
            val limits = rules.single { it.id == m.ruleId }.limits
            assertTrue(m.ruleId, "easyLowRpm" in limits && "easyHighRpm" in limits)
        }
    }
}
