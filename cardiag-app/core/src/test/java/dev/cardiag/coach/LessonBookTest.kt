package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonBookTest {
    private val book = LessonBook.load()

    @Test fun sixLessonsInOrder() =
        assertEquals(listOf("throttle", "brakes", "fuel", "clutch", "gears", "warm-up"), book.lessons.map { it.id })

    @Test fun titlesAndLines() {
        assertEquals(
            listOf(
                "Throttle control" to "Smooth on the accelerator.",
                "Brake control" to "Slowing evenly, starting early.",
                "Fuel-saving habits" to "Easy revs, coasting in gear, less idling.",
                "Clutch control" to "Quick, clean use of the clutch.",
                "Smooth gear changes" to "Revs that match the road when the clutch comes up.",
                "Warm-up" to "For a cold start.",
            ),
            book.lessons.map { it.title to it.line },
        )
    }

    @Test fun everyRuleExists() {
        val ids = RuleBook.load().rules.map { it.id }.toSet()
        for (l in book.lessons) {
            for (id in l.rules + l.measures.map { it.ruleId }) assertTrue("${l.id}: $id", id in ids)
        }
    }

    @Test fun everyLessonIsComplete() {
        for (l in book.lessons) {
            assertTrue(l.id, l.measures.size in 2..3)
            assertTrue(l.id, l.learn.isNotEmpty() && l.listensFor.isNotEmpty())
            assertEquals(l.id, 5, l.minChances)
        }
    }

    @Test fun onlyWarmUpIsColdOnly() =
        assertEquals(listOf("warm-up"), book.lessons.filter { it.coldOnly }.map { it.id })

    @Test fun learnRunsOneToTwoMinutes() {
        for (l in book.lessons) {
            val words = l.learn.sumOf { p -> p.split(Regex("\\s+")).count { it.isNotBlank() } }
            assertTrue("${l.id}: $words words", words in 150..330)
        }
    }

    @Test fun listensForHasNoNumbers() {
        for (l in book.lessons) for (s in l.listensFor) assertFalse(s, s.any(Char::isDigit))
    }

    @Test fun lessonById() {
        assertEquals("Clutch control", book.lesson("clutch")?.title)
        assertEquals(null, book.lesson("none"))
    }
}
