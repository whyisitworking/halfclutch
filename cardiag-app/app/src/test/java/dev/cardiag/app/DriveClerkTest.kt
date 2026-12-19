package dev.cardiag.app

import dev.cardiag.board.FakeClock
import dev.cardiag.drive.DriveStore
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout

class DriveClerkTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val noHanging: Timeout = Timeout.seconds(30)
    private val store get() = DriveStore(folder.root, "0.1") { Long.MAX_VALUE }
    private val state = MutableStateFlow(RecorderState(link = Link.LISTENING))
    private val clerk by lazy { DriveClerk(store, FakeClock(5_000), { 1L }, state) }

    /** It once ran before it was fully built, and now and then died at birth. */
    @Test fun doesNothingUntilStarted() {
        store.create(1, 1011, demo = false).frame(0, "t1230".toByteArray(), 5)
        clerk.record()
        Thread.sleep(100)
        assertFalse(store.list().single().ended)
        assertFalse(state.value.recording)
        clerk.start(); clerk.settle()
        assertTrue(state.value.recording)
        assertEquals("the old drive was closed first", 1, store.list().count { it.ended })
        clerk.quit()
        assertEquals(2, store.list().count { it.ended })
    }
}
