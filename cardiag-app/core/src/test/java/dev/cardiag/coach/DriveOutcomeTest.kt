package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DriveOutcomeTest {
    private val rules = RuleBook.load().rules
    private val lessons = LessonBook.load()

    private class Counted(rule: Rule, chances: Int, found: Int, override val evidence: Map<String, Float> = emptyMap()) : Detector(rule) {
        init { this.chances = chances; this.found = found }
        override fun step(m: Moment, recent: Recent): Finding? = null
    }

    private fun detectors(vararg counts: Pair<String, Pair<Int, Int>>): List<Detector> {
        val given = counts.toMap()
        return rules.map { r -> given[r.id].let { Counted(r, it?.first ?: 0, it?.second ?: 0) } }
    }

    @Test fun keepsTheDriveAsItEnded() {
        val ds = detectors("hard-braking" to (20 to 4), "pedal-jab" to (30 to 3))
        val said = mutableListOf(Utterance("hard-braking", "x", Why.AFTER, 1L) to 5_000L)
        val o = DriveOutcome.of(ds, said, runningMs = 10 * 60_000L, kmh = FloatArray(600) { 40f }, endedAtMs = 99L)
        // the detectors and the log are reset for the next drive; the outcome is not
        ds.forEach(Detector::reset)
        said.clear()
        assertEquals("10 minutes, town and open road", o.description)
        assertEquals(1, o.said.size)
        val jab = o.tallies.single { it.rule.id == "pedal-jab" }
        assertEquals(30, jab.chances)
        assertEquals(3, jab.found)
        assertEquals(true, jab.lessonOnly)
        assertEquals(rules.map { it.id }, o.tallies.map { it.rule.id })
    }

    @Test fun lessonOnlyRulesStayOutOfTheSummary() {
        val o = DriveOutcome.of(detectors("pedal-jab" to (30 to 30)), emptyList(), 10 * 60_000L, FloatArray(0), 0L)
        val s = summarise(o) { "" }!!
        assertEquals(emptyList<String>(), s.improve.map { it.ruleId })
        // the review sees them
        val r = review(o, lessons.lesson("throttle")!!, null, 5L).first
        assertEquals("30 of 30", r.rows.first().thisDrive)
    }

    @Test fun underThreeMinutesNoSummaryAndTooFewChances() {
        val o = DriveOutcome.of(detectors("pedal-jab" to (30 to 1), "sudden-lift" to (30 to 0)), emptyList(), 3 * 60_000L - 1, FloatArray(0), 0L)
        assertNull(summarise(o) { "" })
        val (r, kept) = review(o, lessons.lesson("throttle")!!, null, 5L)
        assertEquals("Too few chances to judge throttle control on this drive.", r.change)
        assertNull(kept)
        assertNotNull(summarise(o.copy(runningMs = 3 * 60_000L)) { "" })
    }
}
