package dev.cardiag.app

import dev.cardiag.scan.ScanInUseException
import dev.cardiag.ui.Sharing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException

/** How a share's packing ends: a failure is shown and logged, never thrown at the screen; cancelling is not a failure. */
class DriveSharesTest {
    private val state = MutableStateFlow(Sharing())
    private val logged = mutableListOf<Exception>()
    private fun pack(noRoom: Boolean = false, block: () -> File) = runBlocking { packing("1", state, { noRoom }, { logged += it }) { block() } }

    @Test fun aPackedFileIsHandedOn() {
        val file = File("x.zip")
        assertEquals(file, pack { file })
        assertEquals(Sharing(), state.value)
    }

    /** Any failure, not only I/O, is kept as failed and logged, so the app does not crash. */
    @Test fun anyFailureIsShownNotThrown() {
        assertNull(pack { throw IllegalStateException("zip") })
        assertEquals(Sharing(failed = "1"), state.value)
        assertTrue(logged.single() is IllegalStateException)
    }

    @Test fun noRoomIsSaid() {
        assertNull(pack(noRoom = true) { throw IOException("ENOSPC") })
        assertEquals(Sharing(failed = "1", noRoom = true), state.value)
    }

    @Test fun aScanBeingWrittenIsInUse() {
        assertNull(pack { throw ScanInUseException("1", "being written") })
        assertEquals(Sharing(inUse = "1"), state.value)
    }

    /** Cancelling is not a failure: the packing is let go, and the cancellation goes on up. */
    @Test fun cancellingIsNotAFailure() {
        try {
            pack { throw CancellationException("left") }
            fail("cancellation is rethrown")
        } catch (_: CancellationException) {
        }
        assertEquals(Sharing(), state.value)
        assertEquals(emptyList<Exception>(), logged)
    }

    /** An Error is not caught, but sharing is not left blocked by it. */
    @Test fun anErrorDoesNotBlockSharing() {
        try {
            pack { throw StackOverflowError() }
            fail("an Error goes on up")
        } catch (_: StackOverflowError) {
        }
        assertEquals(Sharing(), state.value)
    }

    /** No room is the phone's ENOSPC anywhere in the causes. */
    @Test fun noRoomIsFoundInTheCauses() {
        val enospc = IOException("ENOSPC")
        assertTrue(noRoom(IOException("zip", IllegalStateException("write", enospc))) { it === enospc })
        assertFalse(noRoom(IOException("zip", IllegalStateException("write"))) { it === enospc })
    }

    @Test fun oneAtATime() {
        state.value = Sharing(packing = "2")
        assertNull(pack { error("not packed") })
        assertEquals(Sharing(packing = "2"), state.value)
    }

    /** While a drive is being saved the page can say which of its two buttons is busy. */
    @Test fun savingSaysThatItSaves() {
        var during: Sharing? = null
        runBlocking { packing("1", state, { false }, { logged += it }, saving = true) { during = state.value } }
        assertEquals(Sharing(packing = "1", saving = true), during)
        assertEquals(Sharing(), state.value)
    }
}
