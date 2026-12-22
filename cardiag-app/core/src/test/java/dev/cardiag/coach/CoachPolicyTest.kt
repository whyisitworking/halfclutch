package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The coach's own way of speaking, at Rare and at Often. */
class CoachPolicyTest {
    private val book = RuleBook.load()
    private val habit = book.rules.single { it.id == "clutch-waiting" }
    private val after = book.rules.first { it.kind == Kind.AFTER }

    private fun coach(level: Level) = SpeechRun(gate(CoachPolicy(book.rules, level)))

    @Test fun rareSaysOnceAndWaitsTenMinutes() {
        val r = coach(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        assertEquals(Why.HABIT, r.said[0].first.why)
        assertEquals(habit.phrases.first(), r.said[0].first.text)
        // another rule, 5 minutes later: too soon
        val other = book.rules.first { it.kind == Kind.SPOKEN && it.id != habit.id }
        r.play(10_000, 300_000, shape = ::cruise)
        r.s.found(Finding(other.id, 300_000))
        r.play(300_000, 330_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        // after 10 minutes from the first: a fresh finding is said
        r.play(330_000, 610_000, shape = ::cruise)
        r.s.found(Finding(other.id, 610_000))
        r.play(610_000, 620_000, shape = ::cruise)
        assertEquals(2, r.said.size)
        // the same rule never again
        r.play(620_000, 1_300_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 1_300_000))
        r.play(1_300_000, 1_310_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }

    @Test fun rareIgnoresAfterRules() {
        val r = coach(Level.RARE)
        r.s.found(Finding(after.id, 1_000))
        r.play(0, 10_000, shape = ::cruise)
        r.play(10_000, 20_000, shape = ::stand)
        assertTrue(r.said.isEmpty())
    }

    @Test fun oftenRepeatsAfterTwoMinutes() {
        val r = coach(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.play(10_000, 100_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 100_000))
        r.play(100_000, 120_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        // the 100 s finding waits for two minutes after the first, and is said at 125 s
        r.play(120_000, 130_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 130_000))
        r.play(130_000, 140_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }

    @Test fun oftenSaysAfterRuleAtStandstill() {
        val r = coach(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(after.id, 5_000))
        r.play(5_000, 20_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
        r.play(20_000, 24_000, shape = ::stand)
        assertEquals(1, r.said.size)
        assertEquals(Why.AFTER, r.said[0].first.why)
        // once per drive
        r.s.found(Finding(after.id, 30_000))
        r.play(24_000, 200_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun praiseAfterThreeCleanChances() {
        val r = coach(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.clean(habit.id)
        r.s.clean(habit.id)
        r.play(10_000, 100_000, shape = ::stand)
        assertEquals(1, r.said.size)
        r.s.clean(habit.id)
        r.play(100_000, 104_000, shape = ::stand)
        assertEquals(2, r.said.size)
        assertEquals(Why.PRAISE, r.said[1].first.why)
        assertEquals(habit.praise.first(), r.said[1].first.text)
        // once per drive
        repeat(3) { r.s.clean(habit.id) }
        r.play(104_000, 300_000, shape = ::stand)
        assertEquals(2, r.said.size)
    }

    /** Only habits once said earn praise outside a lesson; an after-drive rule has praise for lessons alone. */
    @Test fun plainDriveNeverPraisesAnAfterRule() {
        for (rule in book.rules.filter { it.kind == Kind.AFTER }) {
            assertTrue(rule.id, rule.praise.isNotEmpty())
            val r = coach(Level.OFTEN)
            r.play(0, 5_000, shape = ::cruise)
            r.s.found(Finding(rule.id, 5_000))
            r.play(5_000, 24_000, shape = ::stand)
            assertEquals(listOf(Why.AFTER), r.said.map { it.first.why })
            repeat(5) { r.s.clean(rule.id) }
            r.play(24_000, 300_000, shape = ::stand)
            assertEquals(rule.id, listOf(Why.AFTER), r.said.map { it.first.why })
        }
    }

    @Test fun aHabitAgainRestartsTheCount() {
        val r = coach(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        r.s.clean(habit.id)
        r.s.clean(habit.id)
        r.s.found(Finding(habit.id, 10_000)) // a chance that closed on its finding
        r.s.clean(habit.id)
        r.play(10_000, 100_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun sixtySecondsBetweenAny() {
        val r = coach(Level.OFTEN)
        val other = book.rules.first { it.kind == Kind.SPOKEN && it.id != habit.id }
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 8_000, shape = ::cruise)
        r.s.found(Finding(other.id, 8_000))
        r.play(8_000, 30_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        // the second finding is dropped at 38 s, before 60 s from the first is over
        r.play(30_000, 80_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.found(Finding(other.id, 80_000))
        r.play(80_000, 90_000, shape = ::cruise)
        assertEquals(2, r.said.size)
        assertTrue(r.said[1].second - r.said[0].second >= 60_000)
    }

    @Test fun oneHabitAllDrive() {
        for ((level, most) in listOf(Level.RARE to 1, Level.OFTEN to 20)) {
            val r = coach(level)
            var t = 0L
            while (t < 40 * 60_000L) {
                r.play(t, t + 90_000, shape = ::cruise)
                t += 90_000
                r.s.found(Finding(habit.id, t))
            }
            r.play(t, t + 10_000, shape = ::cruise)
            assertTrue("$level said ${r.said.size}", r.said.size in 1..most)
            assertEquals(r.said.size, r.s.said.size)
        }
    }

    @Test fun lessonOnlyRulesAreNotSpokenOutsideALesson() {
        val only = book.rules.first { it.lessonOnly }
        val r = coach(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(only.id, 5_000))
        r.play(5_000, 30_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }
}
