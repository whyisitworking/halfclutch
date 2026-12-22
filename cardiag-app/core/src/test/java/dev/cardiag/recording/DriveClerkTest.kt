package dev.cardiag.recording

import dev.cardiag.board.FakeClock
import dev.cardiag.drive.Gap
import dev.cardiag.drive.DriveStore
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.util.concurrent.CountDownLatch

class DriveClerkTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val noHanging: Timeout = Timeout.seconds(30)
    private val clock = FakeClock(5_000)
    private val state = MutableStateFlow(RecorderState())
    private val line = "t1230".toByteArray()
    private var started = false
    private val store get() = DriveStore(folder.root, "0.1") { Long.MAX_VALUE }
    /** Holds storage up, as a slow phone does. */
    private val gate = CountDownLatch(1)
    @Volatile private var slow = false
    /** Storage fails with something other than an IOException. */
    @Volatile private var broken = false
    private val clerk by lazy {
        DriveClerk(DriveStore(folder.root, "0.1") { if (slow) gate.await(); if (broken) throw IllegalStateException("broken"); Long.MAX_VALUE }, clock, { 1L }, state)
    }

    private fun start() { clerk.start(); started = true; clerk.plugged(1011, demo = false); clerk.settle() }
    private fun eventually(what: String, test: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!test()) { if (System.nanoTime() > end) throw AssertionError("never: $what"); Thread.sleep(1) }
    }

    @After fun end() { gate.countDown(); if (started) clerk.quit() }

    /** Anything but an IOException ends the drive too, and is logged; the clerk lives on and nobody waits for ever. */
    @Test fun anUnexpectedErrorEndsTheDriveButNotTheClerk() {
        start()
        broken = true
        clerk.record()
        assertTrue(clerk.settle())
        assertFalse(state.value.recording)
        assertTrue(state.value.appFault)
        assertFalse("not storage", state.value.storageFailed)
        broken = false
        clerk.record()
        assertTrue(clerk.settle())
        assertTrue(state.value.recording)
        assertFalse(state.value.appFault)
    }

    /** A fault mid-drive ends it, says so in its notes, and counts as one drive ended. */
    @Test fun aFaultMidDriveIsWrittenInTheDrive() {
        start()
        clerk.record()
        clerk.settle()
        val before = state.value.drives
        broken = true
        clock.ms += 6_000 // the next flush asks for the free space
        clerk.frame(clock.ms, line)
        clerk.frame(clock.ms + 10, line)
        assertTrue(clerk.settle())
        assertFalse(state.value.recording)
        assertTrue(state.value.appFault)
        assertEquals(before + 1, state.value.drives)
        val info = store.list().single()
        assertTrue(info.ended)
        assertEquals("app fault", info.endedBy)
    }

    @Test fun settleGivesUpWaitingAfterItsTime() {
        start()
        slow = true
        clerk.record()
        assertFalse(clerk.settle(timeoutMs = 50))
        gate.countDown()
        assertTrue(clerk.settle())
    }

    /** It once ran before it was fully built, and now and then died at birth. */
    @Test fun doesNothingUntilStarted() {
        store.create(1, 1011, demo = false).frame(0, line, line.size)
        clerk.plugged(1011, demo = false); clerk.record()
        assertFalse(state.value.recording)
        assertFalse(store.list().single().ended)
        start()
        assertTrue(state.value.recording)
    }

    @Test fun repairsOldDrivesWithoutHoldingUpNewOnes() {
        store.create(1, 1011, demo = false).apply { frame(0, line, line.size); tick(5_000) }
        val before = state.value.drives
        start(); clerk.record(); clerk.settle()
        assertTrue(state.value.recording)
        eventually("the screens hear that a drive was repaired") { state.value.drives > before && store.list().any { it.ended } }
    }

    @Test fun recordNeedsABoard() {
        clerk.start(); started = true
        clerk.record(); clerk.settle()
        assertFalse(state.value.recording)
        clerk.plugged(1011, demo = false); clerk.record(); clerk.unplugged(); clerk.stop(); clerk.record(); clerk.settle()
        assertFalse(state.value.recording)
    }

    @Test fun slowStorageNeverHoldsUpTheCallerAndLossIsWrittenDown() {
        start(); clerk.record(); clerk.settle()
        slow = true
        clock.ms += 5_000
        clerk.frame(clock.ms, line) // makes the clerk flush, and wait
        var kept = 0
        var t = clock.ms
        while (clerk.frame(++t, line)) kept++
        assertTrue("$kept", kept in 19_000..20_000)
        assertFalse(clerk.frame(++t, line))
        clock.ms = t
        clerk.mark(); clerk.stop() // returns at once although the queue is full
        slow = false; gate.countDown(); clerk.settle()
        val drive = store.list().single { it.ended }
        assertEquals("lost", drive.gaps.single().why)
        assertEquals(drive.gaps.toString(), t - 5_000, drive.gaps.single().toMs)
        assertEquals("the mark got through", 1, store.marks(drive.id).size)
    }

    @Test fun lossInOneDriveIsNotCarriedIntoTheNext() {
        slowStorageNeverHoldsUpTheCallerAndLossIsWrittenDown()
        clock.ms += 70_000
        clerk.record(); clerk.settle(); clerk.frame(clock.ms + 5, line); clerk.stop(); clerk.settle()
        assertEquals(1, store.list().count { it.gaps.isEmpty() && it.ended })
    }

    @Test fun marksAreCountedOnlyWhenSaved() {
        start(); clerk.mark(); clerk.settle()
        assertEquals(0, state.value.marks)
        clerk.record(); clerk.mark(); clerk.settle()
        assertEquals(1, state.value.marks)
    }

    /** A long press is known only after half a second, so its mark belongs a little earlier. */
    @Test fun aMarkMayBeAboutAMomentAgoButNotBeforeTheDrive() {
        start(); clerk.record(); clerk.settle(); clock.ms += 3_000
        clerk.mark(clock.ms - 500); clerk.mark(clock.ms - 9_000); clerk.settle()
        assertEquals(listOf(2_500L, 0L), store.marks(store.list().single().id).map { it.tMs })
    }

    @Test fun wordsAreKeptWithTheirMarkEvenIfTheDriveHasJustEnded() {
        start(); clerk.record(); clerk.settle(); clock.ms += 3_000
        clerk.mark(clock.ms); clerk.words(clock.ms, ShortArray(16)); clerk.settle()
        assertEquals(1, state.value.words)
        clock.ms += 1_000
        clerk.mark(clock.ms); clerk.stop(); clerk.words(clock.ms, ShortArray(16)); clerk.settle()
        val drive = store.list().single()
        assertTrue(drive.ended)
        assertTrue(store.wordsFile(drive.id, 3_000).exists() && store.wordsFile(drive.id, 4_000).exists())
    }

    /** The words are an extra; the drive is what matters. */
    @Test fun wordsThatCannotBeSavedDoNotEndTheDrive() {
        start(); clerk.record(); clerk.settle(); clock.ms += 3_000
        store.wordsFile(store.list().single().id, 3_000).mkdirs() // in the way
        clerk.words(clock.ms, ShortArray(16)); clerk.settle()
        assertTrue(state.value.recording)
        assertFalse(state.value.storageFailed)
        assertEquals(0 to 1, state.value.words to state.value.wordsLost)
    }

    @Test fun aDriveEndedBySilenceIsAsLongAsWhatWasHeard() {
        start(); clerk.record(); clerk.settle(); clock.ms += 4_000; clerk.frame(clock.ms, line); clerk.settle()
        clock.ms += 60_000
        eventually("ended") { !state.value.recording }
        assertEquals(4_000L, state.value.savedMs)
    }

    @Test fun cableThatNeverReturnsEndsTheDriveWhereItWasPulled() {
        start(); clerk.record(); clerk.settle(); clock.ms += 3_000; clerk.frame(clock.ms, line); clerk.unplugged(); clerk.settle()
        clock.ms += 61_000
        eventually("ended") { !state.value.recording }
        assertEquals(3_000, store.list().single().lengthMs)
        assertEquals(3_000L, state.value.savedMs)
    }

    /** One link break: messages until [heardMs], noticed at [noticedMs], back at 10 s. */
    private fun gapOf(heardMs: Long, noticedMs: Long): Gap {
        start(); clerk.record(); clerk.settle()
        val zero = clock.ms
        clock.ms = zero + heardMs; clerk.frame(clock.ms, line); clerk.settle()
        clock.ms = zero + noticedMs; clerk.unplugged(zero + heardMs, "send failed"); clerk.settle()
        clock.ms = zero + 10_000; clerk.plugged(1015, demo = false); clerk.settle()
        clerk.stop(); clerk.settle()
        return store.list().single().gaps.single()
    }

    @Test fun aBreakIsAsLongAsNothingWasHeard() = assertEquals(Gap(3_000, 10_000, "send failed"), gapOf(3_000, 3_560))

    /** A car that had long been quiet: that quiet was recorded, and is no gap. */
    @Test fun aLongQuietBeforeABreakIsNotPartOfIt() = assertEquals(Gap(9_000, 10_000, "send failed"), gapOf(3_000, 9_000))

    @Test fun aDriveStoppedDuringABreakEndsAtTheLastMessage() {
        start(); clerk.record(); clerk.settle(); clock.ms += 3_000; clerk.frame(clock.ms, line); clerk.settle()
        val heard = clock.ms
        clock.ms += 4_000; clerk.unplugged(heard, "not answering"); clerk.settle()
        clerk.stop(); clerk.settle()
        assertEquals(3_000L, state.value.savedMs)
    }

    /** Heard before this drive began: the break is no longer than the drive. */
    @Test fun aBreakDoesNotStartBeforeTheDrive() {
        start(); clock.ms += 1_000; clerk.record(); clerk.settle()
        clerk.unplugged(clock.ms - 500, "send failed"); clerk.settle()
        clock.ms += 2_000; clerk.plugged(1015, demo = false); clerk.stop(); clerk.settle()
        assertEquals(Gap(0, 2_000, "send failed"), store.list().single().gaps.single())
    }
}
