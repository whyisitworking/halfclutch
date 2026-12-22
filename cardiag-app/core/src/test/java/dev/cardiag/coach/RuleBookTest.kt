package dev.cardiag.coach

import dev.cardiag.car.CarProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBookTest {
    private val book = RuleBook.load()
    private val ids = listOf(
        "clutch-waiting", "riding-clutch", "slipping-clutch", "straining", "cold-revs",
        "early-clutch", "accel-then-brake", "hard-braking", "rough-shift", "long-idle", "sudden-lift", "slowing-on-power",
    )
    private val praise = listOf("good-change", "early-lift", "coasting", "steady-speed", "soft-stop", "gentle-start", "clean-stretch", "better-than-last")
    private val advice = listOf("late-upshift", "coasting-neutral", "restless-pedal", "brake-taps", "jerky-stop", "cold-idle")
    private val reported = listOf("quick-start", "fast-bend", "brake-in-bend")
    private val lessonIds = listOf("pedal-jab", "cold-effort")
    private val coachRules = book.rules.filter { !it.lessonOnly }
    private val numberWords = (
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen " +
            "sixteen seventeen eighteen nineteen twenty hundred thousand"
        ).split(" ").toSet()

    @Test fun theFirstRulesInOrder() = assertEquals(ids, coachRules.map { it.id }.take(ids.size))

    @Test fun kinds() {
        fun of(kind: Kind) = coachRules.filter { it.kind == kind }.map { it.id }
        assertEquals(ids.take(5) + ids.takeLast(2) + advice, of(Kind.SPOKEN))
        assertEquals(ids.slice(5..9), of(Kind.AFTER))
        assertEquals(praise, of(Kind.PRAISE))
        assertEquals(listOf("turbo-rest"), of(Kind.REMINDER))
        assertEquals(reported, of(Kind.REPORT))
    }

    /** Each hears the detector whose changes up, or chances, it goes by before its own step. */
    @Test fun rulesThatHearOthersComeAfterThem() {
        val order = book.rules.map { it.id }
        for (id in listOf("good-change", "late-upshift")) assertTrue(id, order.indexOf(id) > order.indexOf("rough-shift"))
        assertEquals(listOf("clean-stretch", "better-than-last"), order.takeLast(2))
    }

    @Test fun lessonOnlyRulesAreOutOfTheCoach() {
        assertEquals(lessonIds, book.rules.filter { it.lessonOnly }.map { it.id })
        assertTrue(book.active(CarProfile.verna()).none { it.lessonOnly })
    }

    @Test fun forLessonTakesLessonOnlyAndCoachRules() {
        val got = book.forLesson(CarProfile.verna(), listOf("pedal-jab", "hard-braking"))
        assertEquals(listOf("pedal-jab", "hard-braking").toSet(), got.map { it.id }.toSet())
    }

    @Test fun lessonOnlyRulesHavePhrasesAndPraise() {
        for (r in book.rules.filter { it.lessonOnly }) assertTrue(r.id, r.phrases.isNotEmpty() && r.praise.isNotEmpty())
    }

    @Test fun voiceIsImogen() {
        assertEquals("Imogen", book.voice)
        assertEquals("gDT1nz7Ie36ZhL-C.safetensors", book.voiceFile)
    }

    @Test fun everyRuleHasWhatItNeeds() {
        for (r in book.rules) {
            assertTrue(r.id, r.reason.isNotBlank() && r.needs.isNotEmpty() && r.limits.isNotEmpty() && r.minChances > 0)
            assertEquals("${r.id}: only a fault is to improve", r.kind.fault, r.title.isNotBlank() && r.improve.isNotBlank())
            assertEquals(r.id, r.well.isNotBlank(), r.wellTitle.isNotBlank())
            assertEquals("${r.id}: what is only reported has no words", r.kind == Kind.REPORT, r.phrases.isEmpty())
            if (r.phrases.isNotEmpty()) assertTrue("${r.id}: three ways to say it", r.phrases.toSet().size >= 3)
        }
    }

    @Test fun reasonsMatchTheSpec() {
        val expected = listOf(
            "wears the clutch's release bearing; neutral and foot off saves it",
            "less control, no engine braking",
            "wears the clutch plate",
            "strains the engine and drivetrain",
            "the oil is not warm yet",
            "loses engine braking and the fuel cut-off",
            "wastes fuel and brakes",
            "wear and comfort",
            "wear on the gearbox and mounts",
            "fuel",
        )
        assertEquals(expected, coachRules.take(10).map { it.reason })
    }

    @Test fun noNumbersInSpokenPhrases() {
        for (r in book.rules) for (p in r.phrases + r.praise) {
            assertFalse("digit in: $p", p.contains(Regex("\\d")))
            val words = p.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
            assertTrue("number word in: $p", words.none { it in numberWords })
        }
    }

    @Test fun phrasesAreShort() {
        for (r in book.rules) for (p in r.phrases + r.praise) {
            assertTrue("too long: $p", p.trim().split(Regex("\\s+")).size <= 12)
            val longest = book.rules.mapNotNull { it.habit }.maxBy { it.length }
            assertTrue("too long for two lines: $p", p.replace("{habit}", longest).length <= 60)
            assertTrue("ends as a sentence: $p", p.endsWith("."))
        }
    }

    @Test fun allActiveOnTheVerna() = assertEquals(coachRules, book.active(CarProfile.verna()))

    @Test fun unknownSignalTurnsARuleOff() {
        val text = TestProfiles.confirmedPedals().text.replace(
            Regex("(\"key\":\\s*\"coolant\"[^}]*?\"status\":\\s*)\"[a-z]+\""), "$1\"unknown\"",
        )
        val profile = CarProfile.load(text)
        assertFalse(profile.trusted("coolant"))
        val active = book.active(profile).map { it.id }
        assertFalse("cold-revs" in active)
        assertTrue("straining" in active)
    }

    /** A car has three pedals, and heard aloud "the pedal" may be any of them. */
    @Test fun thePedalIsNamed() {
        for (r in book.rules) for (p in r.phrases + r.praise + listOfNotNull(r.habit)) assertFalse(p, "pedal" in p.lowercase())
    }

    /** What could let a car roll on into the one ahead, or says what the road is like. */
    @Test fun noPhraseAsksForLessBrakeWithoutRoom() {
        val brake = book.rules.single { it.id == "jerky-stop" }.phrases
        for (p in brake) assertTrue(p, Regex("room|space").containsMatchIn(p.lowercase()))
        for (p in book.rules.single { it.id == "brake-taps" }.phrases) assertTrue(p, Regex("follow|behind another").containsMatchIn(p.lowercase()))
        for (r in book.rules) for (p in r.phrases + r.praise) assertFalse(p, Regex("(off|let|ease up on) the brake").containsMatchIn(p.lowercase()))
    }

    @Test fun sixWaysToSayWhatComesUpMost() {
        for (id in listOf("good-change", "riding-clutch", "accel-then-brake")) assertEquals(id, 6, book.rules.single { it.id == id }.phrases.toSet().size)
    }

    @Test fun everyHabitHasItsOwnWords() {
        val habits = book.rules.mapNotNull { it.habit }
        assertEquals(habits.size, habits.toSet().size)
    }

    /** Each lesson's own limits are limits the rule has, and the coach's are not touched by them. */
    @Test fun lessonLimitsReplaceOnlyWhatIsThere() {
        for (r in book.rules) assertTrue(r.id, r.limits.keys.containsAll(r.inLesson.keys))
        val r = book.rules.single { it.id == "slowing-on-power" }
        assertEquals(100f, r.forLesson().limits["lightPct"])
        assertEquals(25f, r.limits["lightPct"])
    }
}
