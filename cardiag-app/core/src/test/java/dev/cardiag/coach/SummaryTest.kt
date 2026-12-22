package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SummaryTest {
    @get:org.junit.Rule val folder = TemporaryFolder()
    private val rules = RuleBook.load().rules

    /** A detector with its counts already set. */
    private class Counted(rule: Rule, chances: Int, found: Int, override val evidence: Map<String, Float> = emptyMap()) : Detector(rule) {
        init { this.chances = chances; this.found = found }
        override fun step(m: Moment, recent: Recent): Finding? = null
    }

    private fun rule(id: String) = rules.single { it.id == id }

    /** Every rule with no chances, except those given as id to (chances, found). */
    private fun detectors(vararg counts: Pair<String, Pair<Int, Int>>, evidence: Map<String, Float> = emptyMap()): List<Detector> {
        val given = counts.toMap()
        return rules.map { r ->
            val (c, f) = given[r.id] ?: (0 to 0)
            Counted(r, c, f, if (r.id == "rough-shift" || r.id == "good-change") evidence else emptyMap())
        }
    }

    private fun summarise(
        detectors: List<Detector>,
        said: List<Pair<Utterance, Long>> = emptyList(),
        runningMs: Long = 10 * 60_000L,
        kmh: FloatArray = FloatArray(600) { 40f },
        lesson: Boolean = false,
    ) = summarise(DriveOutcome.of(detectors, said, runningMs, kmh, endedAtMs = 99L), lesson) { "t$it" }

    @Test fun underThreeMinutesNothing() {
        assertNull(summarise(detectors(), runningMs = 3 * 60_000L - 1))
        assertEquals(3, summarise(detectors(), runningMs = 3 * 60_000L)!!.minutes)
        assertEquals(3, summarise(detectors(), runningMs = 4 * 60_000L - 1)!!.minutes)
    }

    @Test fun wellNeedsEnoughChances() {
        val cw = rule("clutch-waiting") // minChances 5
        val s = summarise(detectors("clutch-waiting" to (4 to 0), "riding-clutch" to (10 to 0), "straining" to (10 to 0)))!!
        // clutch-waiting had too few chances; the next two in rule order are taken
        assertEquals(listOf("riding-clutch", "straining"), s.well.map { it.ruleId })
        assertEquals("Clutch up while moving, all 10 times", s.well[0].line)
        assertEquals("a positive title under Went well", "Clutch up while moving", s.well[0].title)
        assertEquals(rule("riding-clutch").wellTitle, s.well[0].title)

        val enough = summarise(detectors("clutch-waiting" to (5 to 0), "slipping-clutch" to (12 to 1)))!!
        assertEquals(listOf(cw.id), enough.well.map { it.ruleId })
        assertEquals("Neutral at all 5 stops", enough.well[0].line)
    }

    @Test fun easyUpshiftsGoWell() {
        val easy = mapOf("upshifts" to 12f, "medianUpshiftRpm" to 1_900f, "landings" to 12f, "lowLandings" to 1f)
        val s = summarise(detectors("rough-shift" to (12 to 2), evidence = easy))!!
        assertEquals(listOf("Easy upshifts"), s.well.map { it.title })
        assertEquals("rough-shift", s.well.single().ruleId)

        // begun in the easy band, but many landed where the engine labours, or it is not known where
        for (landed in listOf(mapOf("landings" to 12f, "lowLandings" to 5f), mapOf("landings" to 0f, "lowLandings" to 0f), emptyMap())) {
            val low = mapOf("upshifts" to 12f, "medianUpshiftRpm" to 1_900f) + landed
            assertEquals(emptyList<String>(), summarise(detectors("rough-shift" to (12 to 2), evidence = low))!!.well.map { it.title })
        }

        val few = mapOf("upshifts" to 9f, "medianUpshiftRpm" to 1_900f)
        assertEquals(emptyList<String>(), summarise(detectors("rough-shift" to (9 to 2), evidence = few))!!.well.map { it.title })
        val high = mapOf("upshifts" to 12f, "medianUpshiftRpm" to 2_700f)
        assertEquals(emptyList<String>(), summarise(detectors("rough-shift" to (12 to 2), evidence = high))!!.well.map { it.title })
    }

    @Test fun improveTopTwo() {
        val said = listOf(Utterance("hard-braking", "x", Why.AFTER, 1L) to 5_000L)
        val s = summarise(
            detectors("clutch-waiting" to (6 to 2), "hard-braking" to (20 to 4), "long-idle" to (3 to 2), "straining" to (10 to 1)),
            said = said,
        )!!
        // most found first; clutch-waiting and long-idle tie, and clutch-waiting comes first in the rules
        assertEquals(listOf("hard-braking", "clutch-waiting"), s.improve.map { it.ruleId })
        assertEquals("Hard braking 4 of 20 times", s.improve[0].line)
        assertEquals(rule("hard-braking").reason, s.improve[0].reason)
        assertEquals("t5000", s.improve[0].saidAt)
        assertEquals("Not said aloud", s.improve[1].saidAt)
    }

    /** One of the two places under "went well" goes to something good, when there is any. */
    @Test fun somethingGoodAlwaysGetsAPlace() {
        val counts = arrayOf("riding-clutch" to (66 to 0), "slipping-clutch" to (45 to 0), "straining" to (59 to 0), "coasting" to (4 to 4), "soft-stop" to (3 to 3))
        assertEquals(listOf("riding-clutch", "coasting"), summarise(detectors(*counts))!!.well.map { it.ruleId })
        assertEquals("nothing good, two habits", listOf("riding-clutch", "slipping-clutch"), summarise(detectors(*counts.take(3).toTypedArray()))!!.well.map { it.ruleId })
        assertEquals("no habit, two good", listOf("coasting", "soft-stop"), summarise(detectors(*counts.drop(3).toTypedArray()))!!.well.map { it.ruleId })
        // under a lesson's review the rest of the drive is told as it always was
        assertEquals(listOf("riding-clutch", "slipping-clutch"), summarise(detectors(*counts), lesson = true)!!.well.map { it.ruleId })
    }

    @Test fun theSameTitleIsNotGivenTwice() {
        val s = summarise(detectors("coasting-neutral" to (6 to 0), "coasting" to (4 to 4), "soft-stop" to (3 to 3)))!!
        assertEquals(listOf("coasting-neutral", "soft-stop"), s.well.map { it.ruleId })
    }

    /** One bend may be a hand on the phone, so it takes two. */
    @Test fun oneBendIsNotYetToImprove() {
        for (id in listOf("fast-bend", "brake-in-bend")) {
            assertEquals(emptyList<String>(), summarise(detectors(id to (12 to 1)))!!.improve.map { it.ruleId })
            assertEquals(listOf(id), summarise(detectors(id to (12 to 2)))!!.improve.map { it.ruleId })
        }
    }

    @Test fun onceIsNotOneTimes() {
        for (r in rules.filter { it.kind.fault }) {
            val line = summarise(detectors(r.id to (1 to 1)))!!.improve.singleOrNull()?.line ?: continue
            assertEquals("$line: not a plural after 1", null, Regex("""\b1 (long |steady )?\w+(s|es)\b""").find(line)?.value)
        }
        assertEquals("Hard braking 1 of 1 time", summarise(detectors("hard-braking" to (1 to 1)))!!.improve.single().line)
        assertEquals("Hard braking 1 of 21 times", summarise(detectors("hard-braking" to (21 to 1)))!!.improve.single().line)
        assertEquals("Hard braking 1 of 1,001 times", summarise(detectors("hard-braking" to (1_001 to 1)))!!.improve.single().line)
    }

    /** Something good fills "went well" after the habits that never showed, and is never to improve. */
    @Test fun goodFindings() {
        val s = summarise(detectors("good-change" to (40 to 33), "soft-stop" to (3 to 3), "coasting" to (9 to 2)))!!
        assertEquals(listOf("good-change", "soft-stop"), s.well.map { it.ruleId })
        assertEquals("33 of 40 changes up were smooth and at easy revs", s.well[0].line)
        assertEquals(emptyList<String>(), s.improve.map { it.ruleId })

        val clean = summarise(detectors("straining" to (59 to 0), "good-change" to (40 to 33), "soft-stop" to (3 to 3)))!!
        assertEquals(listOf("straining", "good-change"), clean.well.map { it.ruleId })
        // easy upshifts already tell of the gear changes
        val easy = summarise(detectors("rough-shift" to (40 to 1), "good-change" to (40 to 33), evidence = mapOf("upshifts" to 40f, "medianUpshiftRpm" to 1_900f, "landings" to 40f, "lowLandings" to 2f)))!!
        assertEquals(listOf("rough-shift"), easy.well.map { it.ruleId })
    }

    /** "11 of 39 were smooth" is not something that went well. A count alone needs no share. */
    @Test fun aSmallShareDidNotGoWell() {
        fun well(vararg counts: Pair<String, Pair<Int, Int>>) = summarise(detectors(*counts))!!.well.map { it.ruleId }
        assertEquals(emptyList<String>(), well("good-change" to (39 to 11)))
        assertEquals(emptyList<String>(), well("good-change" to (39 to 19)))
        assertEquals(listOf("good-change"), well("good-change" to (40 to 20)))
        assertEquals(emptyList<String>(), well("early-lift" to (47 to 4)))
        assertEquals(listOf("coasting"), well("coasting" to (40 to 3)))
    }

    /** Changes that land low make the engine labour, though the rule for straining does not hear it. */
    @Test fun noPraiseForNotStrainingWhenChangesLandLow() {
        fun well(low: Float) = summarise(detectors("straining" to (59 to 0), "good-change" to (39 to 11), evidence = mapOf("landings" to 39f, "lowLandings" to low)))!!.well.map { it.ruleId }
        assertEquals(emptyList<String>(), well(22f))
        assertEquals(listOf("straining"), well(3f))
    }

    @Test fun reportedFaultsAreToImproveAndRemindersAreNot() {
        val s = summarise(detectors("quick-start" to (6 to 3), "turbo-rest" to (4 to 4), "better-than-last" to (1 to 1)))!!
        assertEquals(listOf("quick-start"), s.improve.map { it.ruleId })
        assertEquals("Not said aloud", s.improve.single().saidAt)
        assertEquals(emptyList<String>(), s.well.map { it.ruleId })
    }

    @Test fun headlineWords() {
        fun item(id: String) = CoachSummary.Item(id, "T", "L")
        fun headline(well: Int, improve: Int) =
            CoachSummary(0, 10, "", List(well) { item("w$it") }, List(improve) { item("i$it") }).headline()
        assertEquals("Drive done: two things went well, one to improve.", headline(2, 1))
        assertEquals("Drive done: one thing went well.", headline(1, 0))
        assertEquals("Drive done: two things to improve.", headline(0, 2))
        assertEquals("Drive done: one thing went well, two to improve.", headline(1, 2))
        assertEquals("Drive done: nothing to say this time.", headline(0, 0))
    }

    @Test fun descriptionBands() {
        fun describe(vararg kmh: Float, minutes: Int = 40) =
            summarise(detectors(), runningMs = minutes * 60_000L + 59_999, kmh = kmh)!!.description
        // standing seconds are left out of the median
        assertEquals("40 minutes, mostly slow traffic", describe(0f, 0f, 0f, 10f, 20f, 24f))
        assertEquals("40 minutes, town and open road", describe(0f, 25f, 40f, 60f))
        assertEquals("12 minutes, mostly open road", describe(61f, 80f, 90f, 0f, 0f, 0f, 0f, minutes = 12))
        assertEquals("5 minutes, mostly slow traffic", describe(0f, 0f, minutes = 5))
    }

    @Test fun storeRoundTrip() {
        val store = SummaryStore(folder.root.resolve("coach-summary.json"))
        assertNull(store.read())
        val s = summarise(detectors("clutch-waiting" to (6 to 2), "straining" to (10 to 0)))!!
        store.write(s)
        assertEquals(s, store.read())
        store.clear()
        assertNull(store.read())
    }

    @Test fun damagedFileIsNull() {
        val file = folder.root.resolve("coach-summary.json")
        file.writeText("{\"endedAtMs\": 3, \"minu")
        assertNull(SummaryStore(file).read())
        file.writeText("not json at all")
        assertNull(SummaryStore(file).read())
    }
}
