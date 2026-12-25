package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonBookTest {
    private val book = LessonBook.load()

    @Test fun sixLessonsInOrder() =
        assertEquals(listOf("throttle", "brakes", "fuel", "clutch", "gears", "warm-up"), book.lessons.map { it.id })

    /** The words a drawing was approved with (D66). */
    @Test fun titlesAndLines() {
        assertEquals(
            listOf(
                "Throttle control" to "Squeeze the pedal in, and ease it out.",
                "Brake control" to "Lift off early, then brake softly.",
                "Fuel-saving habits" to "Lift right off when you want to slow.",
                "Clutch control" to "Clutch up as soon as the gear is in.",
                "Smooth gear changes" to "Let the revs drop, then the clutch up.",
                "Warm-up" to "Drive off gently until it's warm.",
            ),
            book.lessons.map { it.title to it.line },
        )
    }

    @Test fun everyReasonIsPractisedByALesson() {
        assertEquals(Reason.entries.toSet(), book.lessons.flatMap { it.reasons }.toSet())
        assertEquals("nothing was taught about a cold engine", listOf("warm-up"), book.lessons.filter { it.reasons.isEmpty() }.map { it.id })
    }

    @Test fun learnRunsOneToTwoMinutes() {
        for (l in book.lessons) {
            val words = l.learn.sumOf { p -> p.split(Regex("\\s+")).count { it.isNotBlank() } }
            assertTrue("${l.id}: $words words", words in 150..330)
        }
    }

    @Test fun lessonById() {
        assertEquals("Clutch control", book.lesson("clutch")?.title)
        assertEquals(null, book.lesson("none"))
    }
}
