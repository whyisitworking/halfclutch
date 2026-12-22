package dev.cardiag.ui

import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Practice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
    private val model = LessonsModel(book, { id -> reads += Thread.currentThread().name.substringBefore(" @"); Practice(id, version.get(), 20, emptyMap(), emptyMap()) }, chosen, scope, pool.asCoroutineDispatcher())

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

    /** Opening the lessons reads again: a drive's practice is written just after its lesson is let go of. */
    @Test fun aRefreshReadsAgain() {
        shows(1)
        version.set(2); model.refresh(); shows(2)
        assertEquals(2 * book.lessons.size, reads.size)
    }
}
