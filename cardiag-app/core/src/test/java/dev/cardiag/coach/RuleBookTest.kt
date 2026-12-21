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
    private val numberWords = (
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen " +
            "sixteen seventeen eighteen nineteen twenty hundred thousand"
        ).split(" ").toSet()

    @Test fun tenRulesInOrder() = assertEquals(ids, book.rules.map { it.id })

    @Test fun fiveSpoken() {
        assertEquals(ids.take(5), book.rules.filter { it.kind == Kind.SPOKEN }.map { it.id })
        assertEquals(ids.drop(5), book.rules.filter { it.kind == Kind.AFTER }.map { it.id })
    }

    @Test fun voiceIsImogen() {
        assertEquals("Imogen", book.voice)
        assertEquals("gDT1nz7Ie36ZhL-C.safetensors", book.voiceFile)
    }

    @Test fun everyRuleHasWhatItNeeds() {
        for (r in book.rules) {
            assertTrue(r.id, r.reason.isNotBlank() && r.title.isNotBlank() && r.improve.isNotBlank() && r.well.isNotBlank())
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
        assertEquals(expected, book.rules.map { it.reason })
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

    @Test fun pedalRulesOffUntilConfirmed() {
        val verna = CarProfile.verna()
        val active = book.active(verna).map { it.id }
        assertFalse("clutch-waiting" in active)
        assertTrue("straining" in active)
        assertFalse(book.canSpeak(verna))
        val confirmed = TestProfiles.confirmedPedals()
        assertTrue(book.canSpeak(confirmed))
        assertEquals(ids, book.active(confirmed).map { it.id })
    }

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
