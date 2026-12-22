package dev.cardiag.recording

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.Level
import java.util.logging.Logger

/** Messages a clerk holds for storage before it gives more up: about twenty seconds of a busy bus. */
internal const val MOST_WAITING = 20_000

/** How long [ClerkThread.settle] waits at most. */
internal const val SETTLE_MS = 10_000L

private val log: Logger = Logger.getLogger("dev.cardiag.recording")

/**
 * How a clerk does one job. Storage refusing (IOException) is a storage failure: [storage] ends what is being written,
 * and the screens say so. Anything else is a fault in the app, not in storage; it is logged, and [fault] ends what is
 * being written too, since its files can no longer be trusted. Either way the clerk's thread goes on, so nobody waiting
 * on it ([ClerkThread.settle]) is left waiting.
 */
internal inline fun clerkJob(what: String, storage: () -> Unit, fault: () -> Unit, job: () -> Unit) {
    try {
        job()
    } catch (_: IOException) {
        storage()
    } catch (e: Exception) {
        log.log(Level.WARNING, "$what failed", e)
        fault()
    }
}

/**
 * A clerk's one thread and its one queue ([DriveClerk], [ScanClerk]). Jobs are done in the order asked, one at a time,
 * by [work] on this thread, so nothing a clerk owns needs a lock. Asking never waits. Messages are counted while they
 * wait ([backlog]), so that a clerk can give them up when storage falls too far behind ([full]).
 */
internal class ClerkThread<J : Any>(
    name: String,
    /** Names a job in the log, as "a drive's job". */
    private val what: String,
    private val now: () -> Long,
    private val work: Work<J>,
    /** While [Work.awake]: how long the thread rests before it looks for work, and then how long it waits for some. */
    private val restMs: Long = 0,
    private val tickMs: Long = 0,
) {
    /** What a clerk does on its thread. */
    interface Work<J> {
        /** Before the first job. */
        fun starting() {}

        /** While true, the thread wakes now and then with nothing asked, after resting to take what came in handfuls. */
        fun awake(): Boolean = false

        /** One [job], or null for a wake-up or a [settle]. [tMs] is when it was asked, or now for a wake-up. */
        fun step(job: J?, tMs: Long)

        /** A step threw an IOException. */
        fun storageRefused()

        /** A step threw anything else; it has been logged. */
        fun faulted()

        /** After [quit], once everything asked before it is done. */
        fun ending() {}
    }

    private sealed class Entry(val tMs: Long)
    private class Job<J>(tMs: Long, val job: J, val frame: Boolean) : Entry(tMs)
    private class Settle(tMs: Long, val done: CountDownLatch) : Entry(tMs)
    private class Quit(tMs: Long) : Entry(tMs)

    private val jobs = LinkedBlockingQueue<Entry>()
    private val framesWaiting = AtomicInteger()
    private val thread = Thread(::run, name)

    fun start() = thread.start()

    fun put(job: J, tMs: Long = now()) = jobs.put(Job(tMs, job, frame = false))

    /** A message to keep, counted in [backlog] until the thread takes it. The caller checks [full] first. */
    fun putFrame(job: J, tMs: Long) {
        framesWaiting.incrementAndGet()
        jobs.put(Job(tMs, job, frame = true))
    }

    val backlog: Int get() = framesWaiting.get()

    /** Storage is too far behind: messages are given up instead of asked for. */
    val full: Boolean get() = backlog >= MOST_WAITING

    /** Waits until everything asked so far is done, at most [timeoutMs]; false if it was not done by then. */
    fun settle(timeoutMs: Long = SETTLE_MS): Boolean {
        val done = CountDownLatch(1)
        jobs.put(Settle(now(), done))
        return done.await(timeoutMs, TimeUnit.MILLISECONDS)
    }

    /** Lets everything asked so far be done, then ends the thread, and waits for it. */
    fun quit() {
        jobs.put(Quit(now()))
        thread.join()
    }

    private fun run() {
        work.starting()
        while (true) {
            val entry = if (work.awake()) jobs.poll() ?: gather() else jobs.take()
            if (entry is Quit) break
            if (entry is Job<*> && entry.frame) framesWaiting.decrementAndGet()
            try {
                @Suppress("UNCHECKED_CAST")
                val job = (entry as? Job<J>)?.job
                clerkJob(what, storage = work::storageRefused, fault = work::faulted) { work.step(job, entry?.tMs ?: now()) }
            } finally {
                if (entry is Settle) entry.done.countDown()
            }
        }
        work.ending()
    }

    private fun gather(): Entry? {
        Thread.sleep(restMs)
        return jobs.poll(tickMs, TimeUnit.MILLISECONDS)
    }
}
