package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The coach's own way of speaking: what it picks, how often, and how fresh, at Often and at Rare. */
class CoachPolicyTest {
    private val book = RuleBook.load()
    private fun rule(id: String) = book.rules.single { it.id == id }
    private val habit = rule("clutch-waiting")
    private val minute = 60_000L

    private fun coach(level: Level = Level.OFTEN) = SpeechRun(gate(CoachPolicy(book.rules, level)))

    /** Quiet driving on to [toMs]. */
    private fun SpeechRun.cruiseTo(toMs: Long) = play(at, toMs, shape = ::cruise).also { at = toMs }
    private fun SpeechRun.standTo(toMs: Long) = play(at, toMs, shape = ::stand).also { at = toMs }
    private fun SpeechRun.busyTo(toMs: Long) = play(at, toMs) { cruise(it).copy(brake = true) }.also { at = toMs }
    private var at = 0L

    private fun SpeechRun.find(vararg ids: String) = ids.forEach { s.found(Finding(it, at)) }
    private val SpeechRun.ids get() = said.map { it.first.ruleId }

    // how often

    @Test fun aMinuteBetweenAnyTwoAtOften() {
        val r = coach()
        r.cruiseTo(5_000)
        while (at < 10 * minute) { r.find("good-change", "steady-speed", "gentle-start", "riding-clutch", "clutch-waiting", "cold-revs"); r.cruiseTo(at + 5_000) }
        val times = r.said.map { it.second }
        assertEquals(10, times.size)
        assertTrue(times.zipWithNext().all { (a, b) -> b - a >= minute })
    }

    @Test fun tenMinutesBetweenAnyTwoAtRareAndThePointsAreTheSame() {
        val r = coach(Level.RARE)
        r.cruiseTo(5_000)
        while (at < 25 * minute) { r.find("good-change", "riding-clutch"); r.cruiseTo(at + 5_000) }
        assertEquals(listOf("good-change", "riding-clutch", "good-change"), r.ids)
        assertTrue(r.said.zipWithNext().all { (a, b) -> b.second - a.second >= 10 * minute })
    }

    @Test fun aPointWaitsFiveMinutesAndIsSaidThreeTimesAtMost() {
        for (id in listOf("riding-clutch", "good-change", "accel-then-brake")) {
            at = 0
            val r = coach()
            r.cruiseTo(5_000)
            while (at < 40 * minute) { r.find(id); r.cruiseTo(at + 5_000) }
            assertEquals(id, 3, r.said.size)
            assertTrue(id, r.said.zipWithNext().all { (a, b) -> b.second - a.second >= 5 * minute })
        }
    }

    @Test fun manyBrakePressesAreSaidOnceADrive() {
        val r = coach()
        r.cruiseTo(5_000)
        while (at < 20 * minute) { r.find("brake-taps"); r.cruiseTo(at + 5_000) }
        assertEquals(listOf("brake-taps"), r.ids)
    }

    // what it takes

    @Test fun praiseAndAdviceTakeTurnsWhenBothWait() {
        val r = coach()
        r.cruiseTo(5_000)
        while (at < 6 * minute) { r.find("good-change", "steady-speed", "gentle-start", "riding-clutch", "clutch-waiting", "cold-revs"); r.cruiseTo(at + 5_000) }
        assertEquals(listOf(true, false, true, false, true, false), r.said.map { it.first.why == Why.PRAISE })
    }

    @Test fun oneKindAloneIsStillSaid() {
        val r = coach()
        r.cruiseTo(5_000)
        r.find("riding-clutch")
        r.cruiseTo(70_000)
        r.find("late-upshift")
        r.cruiseTo(80_000)
        assertEquals(listOf("riding-clutch", "late-upshift"), r.ids)
    }

    @Test fun thePointSaidLeastComesFirst() {
        val r = coach()
        r.cruiseTo(5_000)
        r.find("good-change")
        r.cruiseTo(6 * minute)
        r.busyTo(at + 4_000)
        r.find("steady-speed")
        r.busyTo(at + 1_000)
        // the newer, but said before
        r.find("good-change")
        r.cruiseTo(at + 10_000)
        assertEquals(listOf("good-change", "steady-speed"), r.ids)
    }

    @Test fun amongEqualsTheNewestIsTaken() {
        val r = coach()
        r.busyTo(5_000)
        r.find("good-change")
        r.busyTo(6_000)
        r.find("steady-speed")
        r.cruiseTo(15_000)
        assertEquals(listOf("steady-speed"), r.ids)
    }

    @Test fun whatIsOnlyReportedIsNeverSaid() {
        for (r in book.rules.filter { it.kind == Kind.REPORT || it.lessonOnly }) {
            at = 0
            val run = coach()
            run.cruiseTo(5_000)
            run.find(r.id)
            run.cruiseTo(20_000)
            run.standTo(30_000)
            assertTrue(r.id, run.said.isEmpty())
        }
    }

    // how fresh

    /** Found while busy, then quiet after [busyMs]: is it still said? */
    private fun lasts(id: String, busyMs: Long): Boolean {
        at = 0
        val r = coach()
        r.busyTo(5_000)
        r.find(id)
        r.busyTo(5_000 + busyMs)
        r.cruiseTo(at + 5_000)
        return r.said.isNotEmpty()
    }

    @Test fun eachKindGoesStaleInItsOwnTime() {
        // the road is quiet 3.5 s after the brake
        for ((id, life) in listOf("good-change" to 20_000L, "riding-clutch" to 30_000L, "accel-then-brake" to 60_000L)) {
            assertTrue(id, lasts(id, life - 5_000))
            assertTrue(id, !lasts(id, life))
        }
    }

    // where

    @Test fun whatIsAboutAStopMayBeSaidAtIt() {
        for (r in book.rules.filter { !it.lessonOnly && it.kind != Kind.REPORT }) {
            at = 0
            val run = coach()
            run.busyTo(5_000)
            run.find(r.id)
            run.standTo(10_000)
            assertEquals(r.id, r.atStop, run.said.isNotEmpty())
        }
        assertTrue(book.rules.filter { it.kind == Kind.AFTER }.all { it.atStop })
    }

    @Test fun backThereIsSaidAtAQuietMomentToo() {
        val r = coach()
        r.cruiseTo(5_000)
        r.find("hard-braking")
        r.cruiseTo(10_000)
        assertEquals(listOf(Why.AFTER), r.said.map { it.first.why })
    }

    // one event, one word

    @Test fun aFaultTakesBackThePraiseForTheSameThing() {
        for (order in listOf(listOf("early-lift", "hard-braking"), listOf("hard-braking", "early-lift"))) {
            at = 0
            val r = coach()
            r.busyTo(5_000)
            r.find(order[0])
            r.busyTo(8_000)
            r.find(order[1])
            r.cruiseTo(15_000)
            assertEquals(listOf("hard-braking"), r.ids)
        }
    }

    @Test fun aFaultLeavesOtherPraiseAlone() {
        val r = coach()
        r.busyTo(5_000)
        r.find("good-change", "hard-braking")
        r.cruiseTo(15_000)
        assertEquals(listOf("good-change"), r.ids)
        // and an old fault does not spoil a new event
        at = 0
        val later = coach()
        later.busyTo(5_000)
        later.find("hard-braking")
        later.busyTo(16_000)
        later.find("early-lift")
        later.cruiseTo(25_000)
        assertEquals(listOf("early-lift"), later.ids)
    }

    /** "Nothing to correct" is not said once anything at all has been found, spoken or not. */
    @Test fun anyFaultTakesBackThePraiseForACleanStretch() {
        for (fault in book.rules.filter { it.kind.fault && !it.lessonOnly }) {
            at = 0
            val r = coach()
            r.busyTo(5_000)
            r.find("clean-stretch")
            r.busyTo(8_000)
            r.find(fault.id)
            r.standTo(15_000)
            assertTrue(fault.id, "clean-stretch" !in r.ids)
        }
    }

    @Test fun aReportOnlyFaultTakesBackPraiseToo() {
        val r = coach()
        r.busyTo(5_000)
        r.find("gentle-start", "quick-start")
        r.cruiseTo(15_000)
        assertTrue(r.said.isEmpty())
    }

    /** Told to let it idle for the turbo, the driver is not then told off for idling. */
    @Test fun restingTheTurboIsNotCalledIdling() {
        val r = coach()
        r.standTo(5_000)
        r.find("turbo-rest")
        r.standTo(65_000)
        r.find("long-idle")
        r.standTo(120_000)
        assertEquals(listOf("turbo-rest"), r.ids)
        at = 0
        val alone = coach()
        alone.standTo(5_000)
        alone.find("long-idle")
        alone.standTo(10_000)
        assertEquals(listOf("long-idle"), alone.ids)
    }

    // the words

    @Test fun neverTheSameWordsTwiceRunning() {
        for (seed in 0..30) {
            at = 0
            val random = kotlin.random.Random(seed)
            val r = SpeechRun(gate(CoachPolicy(book.rules, Level.OFTEN) { it.random(random) }))
            r.cruiseTo(5_000)
            while (at < 20 * minute) { r.find("riding-clutch"); r.cruiseTo(at + 5_000) }
            assertEquals(3, r.said.size)
            r.said.zipWithNext().forEach { (a, b) -> assertNotEquals(a.first.text, b.first.text) }
        }
    }

    @Test fun theHabitIsNamed() {
        val r = coach()
        r.cruiseTo(5_000)
        r.s.found(Finding("better-than-last", at, "braking"))
        r.cruiseTo(10_000)
        assertEquals("Your braking is better than last drive.", r.said.single().first.text)
        r.cruiseTo(10 * minute)
        r.s.found(Finding("better-than-last", at, "clutch work"))
        r.cruiseTo(at + 10_000)
        assertEquals("once a drive", 1, r.said.size)
    }

    // a habit mended

    /** The habit is said, then [clean] clean chances. */
    private fun mend(clean: Int, id: String = "riding-clutch"): SpeechRun {
        at = 0
        val r = coach()
        r.cruiseTo(5_000)
        r.find(id)
        r.cruiseTo(70_000)
        repeat(clean) { r.s.clean(id) }
        r.cruiseTo(80_000)
        return r
    }

    @Test fun aHabitSaidEarnsPraiseAfterThreeCleanChances() {
        assertEquals(1, mend(2).said.size)
        val r = mend(3)
        assertEquals(listOf(Why.HABIT, Why.PRAISE), r.said.map { it.first.why })
        assertEquals(rule("riding-clutch").praise.first(), r.said[1].first.text)
        r.cruiseTo(10 * minute)
        repeat(3) { r.s.clean("riding-clutch") }
        r.cruiseTo(at + 10_000)
        assertEquals("once a drive", 2, r.said.size)
    }

    @Test fun aFaultAboutTheSameThingTakesBackThePraiseForAMendedHabit() {
        for (faultFirst in listOf(true, false)) {
            val r = mend(2)
            r.busyTo(at + 1_000)
            if (faultFirst) r.find("hard-braking")
            r.s.clean("riding-clutch")
            if (!faultFirst) r.find("hard-braking")
            r.cruiseTo(at + 10_000)
            assertEquals(listOf("riding-clutch", "hard-braking"), r.ids)
        }
    }

    @Test fun aHabitNeverSaidEarnsNone() {
        val r = coach()
        r.cruiseTo(5_000)
        repeat(5) { r.s.clean("riding-clutch") }
        r.cruiseTo(20_000)
        assertTrue(r.said.isEmpty())
    }

    @Test fun aHabitAgainRestartsTheCount() {
        val r = coach()
        r.cruiseTo(5_000)
        r.find(habit.id)
        r.cruiseTo(70_000)
        repeat(2) { r.s.clean(habit.id) }
        r.find(habit.id)
        r.s.clean(habit.id)
        r.cruiseTo(80_000)
        assertEquals(1, r.said.size)
    }

    /** An after-drive rule's praise is for lessons alone. */
    @Test fun anAfterRuleEarnsNoPraise() {
        for (r in book.rules.filter { it.kind == Kind.AFTER }) assertEquals(r.id, listOf(Why.AFTER), mend(5, r.id).said.map { it.first.why })
    }
}
