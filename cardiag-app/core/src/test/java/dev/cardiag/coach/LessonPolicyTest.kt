package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A lesson's way of speaking: its rules only, a minute apart, praise for clean chances, and the fade. */
class LessonPolicyTest {
    private val book = RuleBook.load()
    private val after = book.rules.first { it.kind == Kind.AFTER }
    private val lessonIds = book.rules.filter { it.kind == Kind.SPOKEN }.take(2).map { it.id }
    private val mine = lessonIds[0]
    private val mine2 = lessonIds[1]

    private fun lessonRun(set: Set<String> = lessonIds.toSet()) = SpeechRun(gate(LessonPolicy(book.rules, set)))

    /** Two clean chances earn one praise; the third fades the lesson. Returns when the praise was said. */
    private fun fade(r: SpeechRun): Long {
        r.play(0, 5_000, shape = ::cruise)
        repeat(2) { r.s.clean(mine) }
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.clean(mine)
        return r.said[0].second
    }

    @Test fun lessonSpeaksOnlyItsRules() {
        val other = book.rules.first { it.kind == Kind.SPOKEN && it.id !in lessonIds }
        val r = lessonRun()
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(other.id, 5_000))
        r.play(5_000, 20_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
        r.s.found(Finding(mine, 20_000))
        r.play(20_000, 25_000, shape = ::cruise)
        assertEquals(listOf(mine), r.said.map { it.first.ruleId })
        assertEquals(Why.HABIT, r.said[0].first.why)
    }

    @Test fun lessonSpeaksAfterRulesWhenQuiet() {
        val a = gate(LessonPolicy(book.rules, setOf(after.id)))
        val r = SpeechRun(a)
        r.play(0, 5_000, shape = ::cruise)
        a.found(Finding(after.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        assertEquals(Why.HABIT, r.said[0].first.why)
        assertEquals(after.id, r.said[0].first.ruleId)
    }

    @Test fun lessonPraisesACleanChance() {
        val r = lessonRun()
        r.play(0, 5_000, shape = ::cruise)
        r.s.clean(mine)
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        assertEquals(Why.PRAISE, r.said[0].first.why)
        assertEquals(book.rules.single { it.id == mine }.praise.first(), r.said[0].first.text)
    }

    @Test fun lessonPraisesAnAfterRule() {
        val r = SpeechRun(gate(LessonPolicy(book.rules, setOf(after.id))))
        r.play(0, 5_000, shape = ::cruise)
        r.s.clean(after.id)
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(listOf(Why.PRAISE), r.said.map { it.first.why })
        assertEquals(after.praise.first(), r.said[0].first.text)
    }

    @Test fun lessonGapIsOneMinute() {
        val r = lessonRun()
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(mine, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        val at = r.said[0].second
        r.s.found(Finding(mine2, at + 55_000))
        r.play(10_000, at + 59_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.play(at + 59_000, at + 65_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }

    @Test fun afterThreeCleanItFadesToFiveMinutes() {
        val r = lessonRun()
        val at = fade(r)
        r.s.found(Finding(mine2, at + 5 * 60_000 - 5_000))
        r.play(10_000, at + 5 * 60_000 - 1_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.play(at + 5 * 60_000 - 1_000, at + 5 * 60_000 + 5_000, shape = ::cruise)
        assertEquals(2, r.said.size)
        assertEquals(Why.HABIT, r.said[1].first.why)
    }

    @Test fun aMistakeEndsTheFade() {
        val r = lessonRun()
        val at = fade(r)
        val faded = at + 5 * 60_000
        r.s.found(Finding(mine2, faded - 5_000))
        r.play(10_000, faded + 5_000, shape = ::cruise)
        assertEquals(2, r.said.size)
        // no longer faded: the next mistake waits only a minute
        r.s.found(Finding(mine, faded + 55_000))
        r.play(faded + 5_000, faded + 70_000, shape = ::cruise)
        assertEquals(3, r.said.size)
    }

    @Test fun lessonSaysTheSameRuleAgainAfterAMinute() {
        val r = lessonRun()
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(mine, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        val at = r.said[0].second
        r.s.found(Finding(mine, at + 65_000))
        r.play(10_000, at + 75_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }

    @Test fun lessonPraiseGoesStale() {
        val r = lessonRun()
        r.play(0, 5_000, shape = ::cruise)
        r.s.clean(mine)
        r.play(5_000, 45_000, listening = true, shape = ::cruise)
        r.play(45_000, 60_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }

    @Test fun aMistakeClearsEarlierPraise() {
        val r = lessonRun()
        r.play(0, 5_000, listening = true, shape = ::cruise)
        r.s.clean(mine)
        r.s.found(Finding(mine2, 5_000))
        r.play(5_000, 100_000, shape = ::cruise)
        assertEquals(listOf(Why.HABIT), r.said.map { it.first.why })
    }

    @Test fun aFindingResetsTheRun() {
        val r = lessonRun()
        r.play(0, 5_000, shape = ::cruise)
        repeat(2) { r.s.clean(mine) }
        r.s.found(Finding(mine2, 5_000))
        r.s.clean(mine)
        r.play(5_000, 10_000, shape = ::cruise)
        // not faded: a later mistake is said a minute after, not five
        val at = r.said.last().second
        r.s.found(Finding(mine2, at + 65_000))
        r.play(10_000, at + 75_000, shape = ::cruise)
        assertEquals(Why.HABIT, r.said.last().first.why)
        assertTrue(r.said.last().second - at < 5 * 60_000)
    }

    @Test fun noPraiseOnceFaded() {
        val r = lessonRun()
        fade(r)
        repeat(3) { r.s.clean(mine) }
        r.play(10_000, 200_000, shape = ::cruise)
        assertEquals(1, r.said.size)
    }

    @Test fun cleanChancesOutsideTheLessonDoNotCount() {
        val other = book.rules.first { it.kind == Kind.SPOKEN && it.id !in lessonIds }
        val r = lessonRun()
        r.play(0, 5_000, shape = ::cruise)
        repeat(3) { r.s.clean(other.id) }
        r.s.clean(mine)
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(listOf(Why.PRAISE), r.said.map { it.first.why })
    }

    @Test fun lessonPraiseAtAStandstill() {
        val r = lessonRun()
        r.play(0, 5_000, shape = ::stand)
        r.s.clean(mine)
        r.play(5_000, 9_000, shape = ::stand)
        assertEquals(listOf(Why.PRAISE), r.said.map { it.first.why })
    }
}
