package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LessonStoreTest {
    @get:org.junit.Rule val folder = TemporaryFolder()
    private val file get() = folder.root.resolve("lessons.json")

    private fun practice(id: String, at: Long) = Practice(id, at, 10, mapOf("x" to 0.1f), mapOf("x" to 20))
    private val review = LessonReview("throttle", "Throttle control", "d", listOf(LessonReview.Row("l", "1 of 2", "—")), "c", "n", true)

    @Test fun keepReplacesOnlyThatLesson() {
        val store = LessonStore(file)
        store.keep(practice("throttle", 1))
        store.keep(practice("brakes", 2))
        store.keep(practice("throttle", 3))
        assertEquals(practice("throttle", 3), store.last("throttle"))
        assertEquals(practice("brakes", 2), store.last("brakes"))
        assertNull(store.last("fuel"))
    }

    @Test fun damagedFileIsEmpty() {
        file.writeText("{\"records\": {\"thr")
        val store = LessonStore(file)
        assertNull(store.last("throttle"))
        assertNull(store.review())
        file.writeText("not json at all")
        assertNull(store.last("throttle"))
    }

    @Test fun reviewSurvivesReopening() {
        LessonStore(file).apply { keep(practice("throttle", 1)); show(review) }
        val reopened = LessonStore(file)
        assertEquals(review, reopened.review())
        assertEquals(practice("throttle", 1), reopened.last("throttle"))
        reopened.show(null)
        assertNull(LessonStore(file).review())
        assertEquals(practice("throttle", 1), LessonStore(file).last("throttle"))
    }
}
