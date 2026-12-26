package dev.cardiag.recording

import dev.cardiag.board.BoardPort
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardKeeperTest {
    private class Usb : UsbDoor {
        var plugged: String? = null
        var allowed = true
        val asked = mutableListOf<String>()
        override fun device() = plugged
        override fun allowed(device: String) = allowed
        override fun ask(device: String) { asked += device }
        override fun open(device: String): BoardPort = throw UnsupportedOperationException()
    }

    private class User : BoardUser {
        override val state = MutableStateFlow(RecorderState())
        val log = mutableListOf<String>()
        override fun attach(demo: Boolean, open: () -> BoardPort) { log += "open"; state.value = state.value.copy(link = Link.CONNECTING, demo = demo) }
        override fun detach() { log += "close"; state.value = state.value.copy(link = Link.NONE) }
        override fun explain(link: Link) { state.value = state.value.copy(link = link) }
    }

    private val usb = Usb()
    private val user = User()
    private val waiting = mutableListOf<Pair<Long, () -> Unit>>()
    private val keeper = BoardKeeper(usb, user, { ms, then -> waiting += ms to then })

    private fun become(change: (RecorderState) -> RecorderState) { user.state.value = change(user.state.value); keeper.check() }
    private fun passTime() { val now = waiting.toList(); waiting.clear(); now.forEach { it.second() } }
    private suspend fun settle() = repeat(5) { yield() }
    private fun listening() { usb.plugged = "a"; keeper.inFront(true); become { it.copy(link = Link.LISTENING) } }

    @Test fun opensWhatIsPluggedInOnceOnly() {
        usb.plugged = "a"
        keeper.inFront(true)
        // Android tells the app about one plugging-in up to three times
        keeper.check(); keeper.check()
        assertEquals(listOf("open"), user.log)
    }

    @Test fun nothingPluggedIn() { keeper.inFront(true); assertEquals(emptyList<String>(), user.log) }

    @Test fun closesInTheBackground() { listening(); keeper.inFront(false); assertEquals(listOf("open", "close"), user.log) }

    @Test fun staysOpenInTheBackgroundWhileRecording() {
        listening(); become { it.copy(recording = true) }
        keeper.inFront(false)
        assertEquals(listOf("open"), user.log)
        // the drive ends from the notification, or by silence
        become { it.copy(recording = false) }
        assertEquals(listOf("open", "close"), user.log)
    }

    /** With the phone in a pocket, also while the ignition is off for a moment and after a drive that was stopped by hand. */
    @Test fun staysOpenInTheBackgroundForADriveToCome() {
        listening(); become { it.copy(auto = true) }
        keeper.inFront(false)
        become { it.copy(link = Link.SILENT) }
        become { it.copy(link = Link.LISTENING, settled = true) }
        assertEquals(listOf("open"), user.log)
        become { it.copy(auto = false) }
        assertEquals(listOf("open", "close"), user.log)
    }

    /** A board that stops answering in a pocket is opened again, as while recording. */
    @Test fun reopensForADriveToCome() {
        listening(); become { it.copy(auto = true) }
        keeper.inFront(false)
        become { it.copy(link = Link.NONE) }
        assertTrue(keeper.waiting.value)
        waiting.removeAll { it.first > 60_000 }
        passTime()
        assertEquals(listOf("open", "open"), user.log)
        usb.plugged = null; keeper.check()
        assertFalse("pulled out", keeper.waiting.value)
    }

    @Test fun aCarQuietForAnHourIsLetGo() {
        fun hourPasses() { val due = waiting.filter { it.first == 3_600_000L }; waiting.removeAll(due); due.forEach { it.second() } }
        listening(); become { it.copy(auto = true) }
        keeper.inFront(false)
        become { it.copy(link = Link.SILENT) }
        become { it.copy(link = Link.LISTENING) }
        hourPasses()
        assertEquals("it was heard again in between", listOf("open"), user.log)
        become { it.copy(link = Link.SILENT) }
        hourPasses()
        assertFalse(keeper.waiting.value)
        assertEquals(listOf("open", "close"), user.log)
    }

    @Test fun waitsForNothingInACarItCannotReadOrAnExample() {
        listening(); become { it.copy(auto = true, strange = true) }
        assertFalse(keeper.waiting.value)
        become { it.copy(strange = false, demo = true) }
        assertFalse(keeper.waiting.value)
    }

    /** A scan of an hour goes on while the phone is in a pocket: its board stays open until it pauses or ends. */
    @Test fun staysOpenInTheBackgroundWhileScanning() = runBlocking {
        val scan = MutableStateFlow(ScanState())
        val watching = launch { keeper.watch(scan) }
        settle()
        listening()
        scan.value = ScanState(running = true); settle()
        keeper.inFront(false)
        assertEquals(listOf("open"), user.log)
        scan.value = ScanState(); settle()
        assertEquals(listOf("open", "close"), user.log)
        watching.cancel()
    }

    /** Only the scans watched say a scan runs: with none watched, the board is let go in the background. */
    @Test fun withNoScansWatchedNothingIsScanning() {
        listening()
        keeper.inFront(false)
        assertEquals(listOf("open", "close"), user.log)
    }

    @Test fun reopensWhenTheBoardIsStillThere() {
        listening(); become { it.copy(recording = true) }
        become { it.copy(link = Link.NONE, paused = true) }
        assertEquals(1, waiting.size)
        keeper.check()
        assertEquals("one try at a time", 1, waiting.size)
        passTime()
        assertEquals(listOf("open", "open"), user.log)
    }

    @Test fun triesLessOftenEachTimeButNeverGivesUp() {
        usb.plugged = "a"; keeper.inFront(true)
        val waits = List(6) { become { it.copy(link = Link.NONE) }; waiting.single().first.also { passTime() } }
        assertEquals(waits.sorted(), waits)
        assertTrue("$waits", waits.first() <= 500 && waits.last() == 5_000L)
    }

    @Test fun doesNotReopenAfterUnplugging() {
        listening(); become { it.copy(link = Link.NONE) }
        usb.plugged = null; keeper.check(); passTime()
        assertEquals(listOf("open", "close"), user.log)
    }

    @Test fun replugOpensTheNewDevice() {
        listening(); usb.plugged = "b"; keeper.check()
        assertEquals(listOf("open", "close", "open"), user.log)
    }

    @Test fun wrongBoardIsLeftAlone() {
        usb.plugged = "a"; keeper.inFront(true); become { it.copy(link = Link.NOT_OUR_BOARD) }
        assertEquals(0, waiting.size); assertEquals(listOf("open"), user.log)
        usb.plugged = null; keeper.check()
        assertEquals("the message goes when the thing is pulled out", Link.NONE, user.state.value.link)
    }

    @Test fun explainsAMissingPermissionAndAsksOnlyWhenTold() {
        usb.allowed = false; usb.plugged = "a"; keeper.inFront(true)
        assertEquals(Link.NEEDS_PERMISSION, user.state.value.link)
        assertEquals(emptyList<String>(), usb.asked)
        keeper.ask()
        assertEquals(listOf("a"), usb.asked)
        usb.allowed = true; keeper.check()
        assertEquals(listOf("open"), user.log)
    }

    @Test fun permissionMessageGoesWithTheBoard() {
        usb.allowed = false; usb.plugged = "a"; keeper.inFront(true)
        usb.plugged = null; keeper.check()
        assertEquals(Link.NONE, user.state.value.link)
    }

    @Test fun theCarWinsOverASample() {
        keeper.inFront(true)
        become { it.copy(link = Link.LISTENING, demo = true, recording = true) }
        usb.plugged = "a"; keeper.check()
        assertEquals("a sample being recorded is left alone", emptyList<String>(), user.log)
        become { it.copy(recording = false) }
        assertEquals("otherwise the car wins", listOf("open"), user.log)
    }

    @Test fun aSampleGoesOnUntilTheBoardIsAllowed() {
        usb.plugged = "a"; usb.allowed = false; keeper.inFront(true)
        become { it.copy(link = Link.LISTENING, demo = true) }
        assertEquals("not allowed yet, so the sample goes on", emptyList<String>(), user.log)
        usb.allowed = true; keeper.check()
        assertEquals(listOf("open"), user.log)
    }

    /** Watching, the keeper checks on every change of the recorder, and when a scan starts or stops, with no call. */
    @Test fun watchingChecksOnEveryChangeAndWhenAScanStartsOrStops() = runBlocking {
        val scan = MutableStateFlow(ScanState())
        val watching = launch { keeper.watch(scan) }
        settle()
        usb.plugged = "a"
        user.state.value = user.state.value.copy(recording = true); settle()
        assertEquals("a drive recorded keeps it open", listOf("open"), user.log)
        user.state.value = user.state.value.copy(link = Link.LISTENING, recording = false); settle()
        assertEquals(listOf("open", "close"), user.log)
        scan.value = ScanState(running = true); settle()
        assertEquals("a scan opens it", listOf("open", "close", "open"), user.log)
        scan.value = ScanState(running = true, asked = 1); settle()
        assertEquals("nothing for a scan going on", listOf("open", "close", "open"), user.log)
        user.state.value = user.state.value.copy(link = Link.LISTENING)
        scan.value = ScanState(); settle()
        assertEquals("a scan ended lets it go", listOf("open", "close", "open", "close"), user.log)
        watching.cancel()
    }
}
