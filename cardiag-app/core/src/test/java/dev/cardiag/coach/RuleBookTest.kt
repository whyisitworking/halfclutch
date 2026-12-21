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
        "early-clutch", "accel-then-brake", "hard-braking", "rough-shift", "long-idle",
    )
    private val lessonIds = listOf("pedal-jab", "sudden-lift", "slowing-on-power", "cold-effort")
    private val coachRules = book.rules.filter { !it.lessonOnly }
    private val numberWords = (
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen " +
            "sixteen seventeen eighteen nineteen twenty hundred thousand"
        ).split(" ").toSet()

    @Test fun tenRulesInOrder() = assertEquals(ids, coachRules.map { it.id })

    @Test fun fiveSpoken() {
        assertEquals(ids.take(5), coachRules.filter { it.kind == Kind.SPOKEN }.map { it.id })
        assertEquals(ids.drop(5), coachRules.filter { it.kind == Kind.AFTER }.map { it.id })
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
            assertTrue(r.id, r.reason.isNotBlank() && r.title.isNotBlank() && r.wellTitle.isNotBlank() && r.improve.isNotBlank() && r.well.isNotBlank())
            assertTrue(r.id, r.needs.isNotEmpty() && r.limits.isNotEmpty() && r.minChances > 0 && r.phrases.isNotEmpty())
            if (r.kind == Kind.SPOKEN) assertEquals(r.id, 2, r.praise.size)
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
        assertEquals(expected, coachRules.map { it.reason })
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
        }
    }

    @Test fun allTenActiveOnTheVerna() = assertEquals(ids, book.active(CarProfile.verna()).map { it.id })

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
}
