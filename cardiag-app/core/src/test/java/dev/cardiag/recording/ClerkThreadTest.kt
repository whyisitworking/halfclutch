package dev.cardiag.recording

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.io.IOException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicLong

class ClerkThreadTest {
    @get:Rule val noHanging: Timeout = Timeout.seconds(30)
    private val clock = AtomicLong(1_000)
    private val done: MutableList<String> = Collections.synchronizedList(mutableListOf())
    /** Every step, as "<job or null>@<time>". */
    private val steps: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val gate = CountDownLatch(1)
    @Volatile private var awake = false
    private var started = false

    private val work = object : ClerkThread.Work<String> {
        override fun starting() { done += "starting" }
        override fun awake() = awake
        override fun step(job: String?, tMs: Long) {
            steps += "$job@$tMs"
            when (job) {
                "hold" -> gate.await()
                "refuse" -> throw IOException("full")
                "break" -> throw IllegalStateException("broken")
                null -> Unit
                else -> done += job
            }
        }
        override fun storageRefused() { done += "refused" }
        override fun faulted() { done += "faulted" }
        override fun ending() { done += "ending" }
    }
    private val clerk = ClerkThread("test clerk", "a test's job", clock::get, work, restMs = 1, tickMs = 5)

    private fun start() { clerk.start(); started = true }

    @After fun end() { gate.countDown(); if (started) clerk.quit() }

    @Test fun settleReturnsOnceEverythingAskedBeforeIsDone() {
        start()
        clerk.put("a")
        clerk.put("b")
        assertTrue(clerk.settle())
        assertEquals(listOf("starting", "a", "b"), done.toList())
    }

    @Test fun settleTimesOutWhileAJobIsHeldUp() {
        start()
        clerk.put("hold")
        assertFalse(clerk.settle(timeoutMs = 50))
        gate.countDown()
        assertTrue(clerk.settle())
    }

    @Test fun quitDrainsWhatWasAskedBeforeItThenEnds() {
        start()
        clerk.put("hold")
        clerk.put("a")
        clerk.put("b")
        val quitting = Thread { clerk.quit() }.apply { start() }
        gate.countDown()
        quitting.join()
        started = false
        assertEquals(listOf("starting", "a", "b", "ending"), done.toList())
    }

    @Test fun aJobIsGivenTheTimeItWasAskedAt() {
        start()
        clerk.put("a")
        clerk.put("b", tMs = 42)
        clock.set(2_000)
        assertTrue(clerk.settle())
        assertEquals(listOf("a@1000", "b@42", "null@2000"), steps.toList())
    }

    @Test fun storageRefusingAndFaultsAreHandedBackAndTheThreadGoesOn() {
        start()
        clerk.put("refuse")
        clerk.put("break")
        clerk.put("a")
        assertTrue(clerk.settle())
        assertEquals(listOf("starting", "refused", "faulted", "a"), done.toList())
    }

    @Test fun framesAreCountedUntilTheThreadTakesThem() {
        clerk.putFrame("f1", 1)
        clerk.putFrame("f2", 2)
        clerk.put("a")
        assertEquals(2, clerk.backlog)
        assertFalse(clerk.full)
        start()
        assertTrue(clerk.settle())
        assertEquals(0, clerk.backlog)
        assertEquals(listOf("f1@1", "f2@2", "a@1000", "null@1000"), steps.toList())
    }

    @Test fun fullAtMostWaiting() {
        repeat(MOST_WAITING) { clerk.putFrame("f", 0) }
        assertTrue(clerk.full)
    }

    @Test fun whileAwakeTheThreadWakesWithNothingAsked() {
        awake = true
        start()
        val end = System.nanoTime() + 5_000_000_000
        while (steps.none { it.startsWith("null@") }) {
            assertTrue("never woke", System.nanoTime() < end)
            Thread.sleep(1)
        }
    }

    @Test fun asleepTheThreadWaitsForWork() {
        start()
        Thread.sleep(50)
        assertTrue(steps.isEmpty())
    }
}
