package dev.cardiag.ui

import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Practice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class LessonsModelTest {
    private val book = LessonBook.load()
    private val pool = Executors.newSingleThreadExecutor { Thread(it, "io") }
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val chosen = MutableStateFlow<String?>(null)
    /** Each read's thread; what it reads is the file's version at that moment. */
    private val reads: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val version = AtomicLong(1)
    private val navigation = Navigation<String> { }
    private val model = LessonsModel(
        book, { id -> reads += Thread.currentThread().name.substringBefore(" @"); Practice(id, version.get(), 20, emptyMap(), emptyMap()) },
        chosen, navigation.place.map { it == Place.Lessons }, scope, pool.asCoroutineDispatcher(),
    )

    @After fun stop() { scope.cancel(); pool.shutdownNow() }

    /** Waits until every lesson's last practice is the one of [v]. */
    private fun shows(v: Long) = runBlocking {
        withTimeout(5_000) { model.practices.first { m -> m.size == book.lessons.size && m.values.all { it?.endedAtWallMs == v } } }
    }

    @Test fun readsTheFileOncePerChangeNeverOnTheCallersThread() {
        shows(1)
        version.set(2); chosen.value = "brakes"; shows(2)
        version.set(3); chosen.value = null; shows(3)
        chosen.value = null
        Thread.sleep(100)
        assertEquals("one read of every lesson at the start and at each change", 3 * book.lessons.size, reads.size)
        assertTrue(reads.toString(), reads.all { it == "io" })
    }

    /**
     * Each time the list is shown it reads again, by whatever way it was reached: a drive's practice is written just
     * after its lesson is let go of, so the read at that change may be too early.
     */
    @Test fun theListShownReadsAgainHoweverItIsReached() {
        shows(1)
        version.set(2); navigation.showLessons(); shows(2)
        navigation.openLesson(book.lessons.first().id)
        version.set(3); navigation.back(); shows(3)
        navigation.back()
        version.set(4); navigation.showLessons(); shows(4)
        assertEquals(4 * book.lessons.size, reads.size)
        assertTrue(reads.toString(), reads.all { it == "io" })
    }
}
