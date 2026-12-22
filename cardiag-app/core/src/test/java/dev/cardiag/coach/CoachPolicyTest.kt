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
        repeat(clean) { r.s.clean(id, Marks().next()) } // later on, not in the slowing it was found in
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

    /** Where a clean chance shows the habit mended, a "back there" remark earns praise too; elsewhere its praise is for lessons alone. */
    @Test fun anAfterRuleEarnsPraiseOnlyWhereACleanChanceShowsIt() {
        val earn = listOf("accel-then-brake", "rough-shift")
        for (r in book.rules.filter { it.kind == Kind.AFTER }) {
            val run = mend(3, r.id)
            assertEquals(r.id, if (r.id in earn) listOf(Why.AFTER, Why.PRAISE) else listOf(Why.AFTER), run.said.map { it.first.why })
            if (r.id !in earn) continue
            assertTrue(run.said[1].first.text in r.praise)
            run.cruiseTo(10 * minute)
            repeat(3) { run.s.clean(r.id, Marks().next()) }
            run.cruiseTo(at + 10_000)
            assertEquals("${r.id}: once a drive", 2, run.said.size)
            assertEquals("${r.id}: two are too few", 1, mend(2, r.id).said.size)
        }
    }

    /** The three clean chances count from when the advice was said, not from when it was found. */
    @Test fun cleanChancesBeforeTheAdviceDoNotCount() {
        for (id in listOf("riding-clutch", "accel-then-brake", "rough-shift")) {
            at = 0
            val r = coach()
            r.busyTo(5_000)
            r.find(id)
            repeat(2) { r.s.clean(id, Marks().next()) }
            r.cruiseTo(70_000)
            assertEquals(id, 1, r.said.size)
            r.s.clean(id, Marks().next())
            r.cruiseTo(80_000)
            assertEquals(id, 1, r.said.size)
        }
    }

    // the independent review of 22 December 2026

    /** What the drive was at when something was found: the slowing, shift, pull-away and cruise under way. */
    private fun SpeechRun.findIn(id: String, marks: Marks, habit: String? = null) = s.found(Finding(id, at, habit, marks))

    /** Praise and a fault about the same slowing are one event however long it lasts; about two slowings, never. */
    @Test fun aFaultTakesBackPraiseForTheSameSlowingOnly() {
        for ((apart, sameOne) in listOf(1_000L to true, 15_000L to true, 1_000L to false)) for (faultFirst in listOf(true, false)) {
            at = 0
            val r = coach()
            r.busyTo(5_000)
            r.findIn(if (faultFirst) "hard-braking" else "early-lift", Marks(slowing = 1))
            r.busyTo(at + apart)
            r.findIn(if (faultFirst) "early-lift" else "hard-braking", Marks(slowing = if (sameOne) 1 else 2))
            r.cruiseTo(at + 4_500)
            assertEquals("$apart $sameOne $faultFirst", if (sameOne) listOf("hard-braking") else listOf("early-lift"), r.ids)
        }
    }

    @Test fun strainingAfterTheChangeTakesBackItsPraise() {
        val r = coach()
        r.busyTo(5_000)
        r.findIn("good-change", Marks(shift = 3))
        r.busyTo(8_000)
        r.findIn("straining", Marks(shift = 3))
        r.cruiseTo(15_000)
        assertEquals(listOf("straining"), r.ids)
    }

    /** A sudden lift for a change up is about that change too. */
    @Test fun aSuddenLiftTakesBackThePraiseForItsChange() {
        val r = coach()
        r.busyTo(5_000)
        r.findIn("sudden-lift", Marks(shift = 3))
        r.busyTo(6_000)
        r.findIn("good-change", Marks(shift = 3))
        r.cruiseTo(12_000)
        assertEquals(listOf("sudden-lift"), r.ids)
    }

    @Test fun aFaultOfTheHabitTakesBackBetterThanLast() {
        for ((fault, said) in listOf("riding-clutch" to false, "rough-shift" to true)) {
            at = 0
            val r = coach()
            r.busyTo(5_000)
            r.s.found(Finding("better-than-last", at, rule("riding-clutch").habit))
            r.busyTo(6_000)
            r.find(fault)
            r.cruiseTo(15_000)
            assertEquals(fault, said, "better-than-last" in r.ids)
        }
    }

    @Test fun praiseForSteadyDrivingIsNotSaidAtAHighSpeed() {
        for ((kmh, count) in listOf(79f to 1, 90f to 0)) for (id in listOf("steady-speed", "clean-stretch")) {
            at = 0
            val r = coach()
            r.busyTo(5_000)
            r.find(id)
            r.play(5_000, 15_000) { cruise(it).copy(kmh = kmh) }
            assertEquals("$id $kmh", count, r.said.size)
        }
    }

    /** "Let it idle before switching off", and the rest about an idling engine, are not said once it is off. */
    @Test fun nothingAboutIdlingOnceTheEngineIsOff() {
        for (id in listOf("turbo-rest", "long-idle", "cold-idle")) for ((rpm, count) in listOf(800f to 1, 0f to 0, null to 0)) {
            at = 0
            val r = coach()
            r.busyTo(5_000)
            r.find(id)
            r.play(5_000, 15_000) { stand(it).copy(rpm = rpm) }
            assertEquals("$id $rpm", count, r.said.size)
        }
    }

    @Test fun aPolicyThatTakesOverMidDriveKnowsTheFaults() {
        val r = SpeechRun(gate(LessonPolicy(book.rules, setOf("pedal-jab"))))
        r.play(0, 5_000) { cruise(it).copy(brake = true) }
        r.s.found(Finding("hard-braking", 5_000, marks = Marks(slowing = 4)))
        r.s.policy = CoachPolicy(book.rules, Level.OFTEN)
        r.s.found(Finding("early-lift", 6_000, marks = Marks(slowing = 4)))
        r.play(5_000, 15_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }

    /** Six wordings for what comes up most, and all are used before any comes again, over as many drives as it takes. */
    @Test fun everyWordingIsUsedBeforeAnyComesAgain() {
        for (id in listOf("good-change", "riding-clutch", "accel-then-brake")) for (seed in 0..20) {
            val random = kotlin.random.Random(seed)
            val policy = { CoachPolicy(book.rules, Level.OFTEN) { it.random(random) } }
            at = 0
            val r = SpeechRun(gate(policy()))
            repeat(6) {
                r.s.begin(book.rules, policy())
                val until = at + 20 * minute
                r.cruiseTo(at + 5_000)
                while (at < until) { r.find(id); r.cruiseTo(at + 5_000) }
            }
            val words = r.said.map { it.first.text }
            assertEquals(18, words.size)
            for (round in words.chunked(6)) assertEquals("$id $words", 6, round.toSet().size)
            words.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
        }
    }

    /** A phrase the voice never ended frees it after 30 s, and counts as said: it is not said again at once. */
    @Test fun aStuckPhraseIsLoggedAsSaid() {
        val gate = gate(CoachPolicy(book.rules, Level.OFTEN))
        val recent = Recent()
        val given = mutableListOf<Long>()
        for (t in 0L until 50_000 step 100) {
            val m = cruise(t)
            recent.add(m)
            if (t % 5_000 == 0L) gate.found(Finding("riding-clutch", t))
            if (gate.next(m, recent) != null) given += t
        }
        assertEquals(1, given.size)
        assertEquals(listOf(given.single()), gate.said.map { it.second })
        assertEquals(null, gate.speaking)
    }

    /** Clean chances that show nothing earn nothing, and do not break the run of those that do. */
    @Test fun onlyCleanChancesThatShowItEarnPraise() {
        val r = mend(2)
        repeat(5) { r.s.clean("riding-clutch", Marks().next(), shows = false) }
        r.cruiseTo(at + 5_000)
        assertEquals(1, r.said.size)
        r.s.clean("riding-clutch", Marks().next())
        r.cruiseTo(at + 5_000)
        assertEquals(2, r.said.size)
    }

    /** Their clean chances are only time passing, at idle too, so their praise is for lessons alone. */
    @Test fun strainingAndColdRevsEarnNoPraise() {
        for (id in listOf("straining", "cold-revs")) assertEquals(id, listOf(Why.HABIT), mend(5, id).said.map { it.first.why })
    }
}
