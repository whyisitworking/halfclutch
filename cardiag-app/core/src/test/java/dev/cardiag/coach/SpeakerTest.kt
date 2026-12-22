package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerTest {
    private val book = RuleBook.load()
    private val habit = book.rules.single { it.id == "clutch-waiting" }
    private val after = book.rules.first { it.kind == Kind.AFTER }

    private fun speaker(level: Level) = Speaker(book.rules, { level })

    /** Cruising at 50 km/h, steady, nothing pressed. */
    private fun cruise(t: Long) = Moment(
        tMs = t, rpm = 2_000f, kmh = 50f, effort = 0.3f, pedal = 20f, coolant = 85f,
        clutch = false, brake = false, turning = false, jolt = 0f,
    )

    private fun stand(t: Long) = cruise(t).copy(kmh = 0f, rpm = 800f, pedal = 0f, effort = 0.1f)

    /** Feeds moments every 100 ms from [fromMs] to [toMs], and returns what was said, marking each as spoken. */
    private class Run(val s: Speaker) {
        val recent = Recent()
        val said = mutableListOf<Pair<Utterance, Long>>()
        fun play(fromMs: Long, toMs: Long, listening: Boolean = false, shape: (Long) -> Moment) {
            var t = fromMs
            while (t < toMs) {
                val m = shape(t)
                recent.add(m)
                s.next(m, recent, listening)?.let { s.spoken(it, t); said += it to t }
                t += 100
            }
        }
    }

    private fun run(level: Level) = Run(speaker(level))

    @Test fun silentNeverSpeaks() {
        val r = run(Level.SILENT)
        r.s.found(Finding(habit.id, 5_000))
        r.s.found(Finding(after.id, 5_000))
        r.play(0, 20_000, shape = ::cruise)
        r.play(20_000, 30_000, shape = ::stand)
        assertTrue(r.said.isEmpty())
    }

    @Test fun rareSaysOnceAndWaitsTenMinutes() {
        val r = run(Level.RARE)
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
        val r = run(Level.RARE)
        r.s.found(Finding(after.id, 1_000))
        r.play(0, 10_000, shape = ::cruise)
        r.play(10_000, 20_000, shape = ::stand)
        assertTrue(r.said.isEmpty())
    }

    private fun speaksWith(shape: (Long) -> Moment, listening: Boolean = false): Boolean {
        val r = run(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 12_000, listening, shape)
        return r.said.isNotEmpty()
    }

    @Test fun notWhileBraking() = assertTrue(!speaksWith({ cruise(it).copy(brake = true) }))
    @Test fun notWhileTurning() = assertTrue(!speaksWith({ cruise(it).copy(turning = true) }))
    @Test fun speaksWhenTurningUnknown() = assertTrue(speaksWith({ cruise(it).copy(turning = null) }))
    @Test fun notWithClutchDown() = assertTrue(!speaksWith({ cruise(it).copy(clutch = true) }))
    @Test fun notAtHighEffort() = assertTrue(!speaksWith({ cruise(it).copy(effort = 0.7f) }))
    @Test fun notWhileListening() = assertTrue(!speaksWith(::cruise, listening = true))

    @Test fun notWhenSpeedOrPedalMoves() {
        assertTrue(!speaksWith({ cruise(it).copy(kmh = 50f + (it % 2_000) / 200f) }))
        assertTrue(!speaksWith({ cruise(it).copy(pedal = if (it % 2_000 < 1_000) 10f else 40f) }))
    }

    @Test fun dropsAfterThirtySeconds() {
        val r = run(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 40_000, listening = true, shape = ::cruise)
        r.play(40_000, 50_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }

    @Test fun oftenRepeatsAfterTwoMinutes() {
        val r = run(Level.OFTEN)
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
        val r = run(Level.OFTEN)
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

    @Test fun notAtAStandstillWhileBraking() {
        val r = run(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(after.id, 5_000))
        r.play(5_000, 30_000) { stand(it).copy(brake = true) }
        assertTrue(r.said.isEmpty())
        r.play(30_000, 31_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun praiseAfterThreeCleanChances() {
        val r = run(Level.OFTEN)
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
            val r = run(Level.OFTEN)
            r.play(0, 5_000, shape = ::cruise)
            r.s.found(Finding(rule.id, 5_000))
            r.play(5_000, 24_000, shape = ::stand)
            assertEquals(listOf(Why.AFTER), r.said.map { it.first.why })
            repeat(5) { r.s.clean(rule.id) }
            r.play(24_000, 300_000, shape = ::stand)
            assertEquals(rule.id, listOf(Why.AFTER), r.said.map { it.first.why })
        }
    }

    /** A finding not spoken now (a lesson about other rules) still breaks the run of clean chances for its praise. */
    @Test fun aFindingNotSpokenStillRestartsTheCount() {
        var lesson: Set<String>? = null
        val r = Run(Speaker(book.rules, { Level.OFTEN }, lesson = { lesson }))
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.clean(habit.id)
        r.s.clean(habit.id)
        lesson = setOf("pedal-jab")
        r.s.found(Finding(habit.id, 10_000))
        lesson = null
        r.s.clean(habit.id)
        r.play(10_000, 100_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun aHabitAgainRestartsTheCount() {
        val r = run(Level.OFTEN)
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
        val r = run(Level.OFTEN)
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

    @Test fun oneAtATimeUntilSpoken() {
        val s = speaker(Level.OFTEN)
        val recent = Recent()
        var first: Utterance? = null
        var second: Utterance? = null
        s.found(Finding(habit.id, 1_000))
        for (t in 0L until 8_000 step 100) {
            val m = cruise(t)
            recent.add(m)
            val u = s.next(m, recent, false)
            if (u != null) { if (first == null) first = u else second = u }
        }
        assertNotNull(first)
        assertNull(second)
    }

    @Test fun oneHabitAllDrive() {
        for ((level, most) in listOf(Level.RARE to 1, Level.OFTEN to 20)) {
            val r = run(level)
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

    @Test fun resetStartsANewDrive() {
        val r = run(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.reset()
        assertTrue(r.s.said.isEmpty())
        r.s.found(Finding(habit.id, 10_000))
        r.play(10_000, 15_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }

    private val lessonIds = book.rules.filter { it.kind == Kind.SPOKEN }.take(2).map { it.id }
    private val mine = lessonIds[0]
    private val mine2 = lessonIds[1]

    private fun lessonRun(set: Set<String>? = lessonIds.toSet()) =
        Run(Speaker(book.rules, { Level.RARE }, lesson = { set }))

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
        val a = Speaker(book.rules, { Level.RARE }, lesson = { setOf(after.id) })
        val r = Run(a)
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
        val r = Run(Speaker(book.rules, { Level.RARE }, lesson = { setOf(after.id) }))
        r.play(0, 5_000, shape = ::cruise)
        r.s.clean(after.id)
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(listOf(Why.PRAISE), r.said.map { it.first.why })
        assertEquals(after.praise.first(), r.said[0].first.text)
    }

    @Test fun lessonOnlyRulesAreNotSpokenOutsideALesson() {
        val only = book.rules.first { it.lessonOnly }
        val r = run(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(only.id, 5_000))
        r.play(5_000, 30_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }

    @Test fun leavingTheLessonDropsWhatItQueued() {
        var set: Set<String>? = lessonIds.toSet()
        val r = Run(Speaker(book.rules, { Level.OFTEN }, lesson = { set }))
        r.play(0, 5_000) { cruise(it).copy(brake = true) }
        r.s.found(Finding(mine, 5_000))
        r.s.clean(mine2)
        set = null
        r.s.leaveLesson()
        r.play(5_000, 30_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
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

    /** Two clean chances earn one praise; the third fades the lesson. Returns when the praise was said. */
    private fun fade(r: Run): Long {
        r.play(0, 5_000, shape = ::cruise)
        repeat(2) { r.s.clean(mine) }
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.clean(mine)
        return r.said[0].second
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

    @Test fun lessonStillSilentWhenTheCoachIs() {
        val r = Run(Speaker(book.rules, { Level.SILENT }, lesson = { setOf(mine) }))
        r.s.found(Finding(mine, 1_000))
        r.s.clean(mine)
        r.play(0, 20_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }
}
