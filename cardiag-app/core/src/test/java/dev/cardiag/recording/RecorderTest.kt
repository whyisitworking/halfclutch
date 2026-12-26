package dev.cardiag.recording

import dev.cardiag.files.Canlog
import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import dev.cardiag.live.Flag
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardPort
import dev.cardiag.board.FakeClock
import dev.cardiag.board.SimBoard
import dev.cardiag.board.TimedLine
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.lines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.File
import java.io.IOException
import java.util.Collections

class RecorderTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val noHanging: Timeout = Timeout.seconds(60)
    private val verna = CarProfile.verna()
    private val capture = javaClass.getResourceAsStream("/idling.log")!!.use { Canlog.read(it) }
    private val clock = FakeClock(1_000_000)
    @Volatile private var limit = clock.ms
    private var wall = 1_797_616_209_055L
    private var free = Long.MAX_VALUE
    private val recorder by lazy { Recorder(DriveStore(folder.root, "0.1") { free }, verna, clock, { wall }) }
    private val store get() = DriveStore(folder.root, "0.1") { free }

    /** Time runs as fast as the computer can, but stops at [limit]. */
    private fun sim(speed: Float = 1f, lines: List<TimedLine> = capture) =
        SimBoard(lines, clock, speed, wait = { if (clock.ms < limit && recorder.backlog < 10_000) clock.ms += it else Thread.sleep(1) })

    private fun eventually(what: String, test: () -> Boolean) {
        val deadline = System.nanoTime() + 20_000_000_000
        while (!test()) {
            if (System.nanoTime() > deadline) throw AssertionError("never happened: $what; ${recorder.state.value}")
            Thread.sleep(1)
        }
    }

    private fun pass(ms: Long) {
        limit += ms
        eventually("time reaches $limit") { clock.ms >= limit }
        recorder.settle()
    }

    private fun attach(port: BoardPort, demo: Boolean = false) {
        recorder.attach(demo) { port }
        limit += 500
        eventually("listening") { recorder.state.value.link == Link.LISTENING }
        pass(0)
    }

    private fun record() { recorder.record(); eventually("recording") { recorder.state.value.recording } }
    private fun stop() { recorder.stop(); eventually("stopped") { !recorder.state.value.recording } }
    private fun linesOf(id: String) = store.lines(id).map { (tMs, text) -> TimedLine(tMs, text) }

    @After fun end() = recorder.shutdown()

    /** The parked car's messages, moving off [afterMs] into them, as its road speed's byte says. */
    private fun movingOff(afterMs: Long): List<TimedLine> {
        val speed = "t%03X8".format(checkNotNull(verna.roadSpeed).id)
        // the capture is 3 s long; ten of them are longer than any test here
        val long = (0 until 10).flatMap { n -> capture.map { TimedLine(it.tMs + n * 3_000, it.text) } }
        return long.map { l -> if (l.tMs < afterMs || !l.text.startsWith(speed)) l else TimedLine(l.tMs, l.text.replaceRange(5 + 2 * 6, 5 + 2 * 7, "14")) }
    }

    @Test fun aDriveRecordsItselfOnceTheCarMovesOff() {
        recorder.autoRecord(true)
        attach(sim(lines = movingOff(5_000))); pass(2_000)
        assertFalse("still warming up", recorder.state.value.recording)
        assertTrue(recorder.state.value.awaitsDrive)
        pass(6_000)
        recorder.state.value.let { assertTrue("$it", it.recording && it.byItself && !it.awaitsDrive) }
        stop(); pass(5_000)
        assertFalse("stopped by hand, it stays stopped while the engine runs", recorder.state.value.recording)
        assertFalse("and does not promise to begin again", recorder.state.value.awaitsDrive)
        assertEquals(1, store.list().size)
        recorder.autoRecord(true); pass(500)
        assertTrue("asked for anew", recorder.state.value.recording)
    }

    @Test fun withoutAutoRecordItOnlySaysThatNothingIsKept() {
        attach(sim(lines = movingOff(3_000))); pass(1_000)
        assertNull(recorder.state.value.unrecordedSinceMs)
        pass(5_000)
        assertFalse(recorder.state.value.recording)
        assertTrue(recorder.state.value.unrecordedSinceMs != null)
        record()
        recorder.state.value.let { assertFalse(it.byItself); assertNull(it.unrecordedSinceMs) }
    }

    @Test fun anExampleNeverRecordsItself() {
        recorder.autoRecord(true)
        attach(sim(lines = movingOff(0)), demo = true); pass(5_000)
        assertFalse(recorder.state.value.recording)
        assertFalse(recorder.state.value.awaitsDrive)
    }

    /** With the phone full, it is tried once and said, not again at every message. */
    @Test fun aDriveThatCannotBeSavedIsNotTriedAgain() {
        recorder.autoRecord(true)
        folder.root.setWritable(false)
        try {
            attach(sim(lines = movingOff(1_000))); pass(5_000)
            recorder.state.value.let { assertTrue("$it", it.storageFailed && !it.recording) }
        } finally { folder.root.setWritable(true) }
        pass(3_000)
        assertFalse(recorder.state.value.recording)
        assertEquals(0, store.list().size)
    }

    @Test fun nothingSavedBeforeRecord() {
        attach(sim()); pass(60_000)
        assertTrue(recorder.snapshot().framesPerSecond > 1_000)
        assertEquals(0, store.list().size)
    }

    @Test fun recordsAndStops() {
        attach(sim()); record(); pass(10_000); stop()
        val info = store.list().single()
        assertTrue(info.ended)
        assertTrue("${info.lengthMs}", info.lengthMs in 9_900..10_000)
        assertEquals(wall, info.startedAtMs)
        assertEquals(1013, info.boardVersion)
        assertTrue("${recorder.state.value.savedMs}", recorder.state.value.savedMs!! in 9_900..10_100)
    }

    @Test fun noFramesLostAtTwiceTheLoad() {
        attach(sim(speed = 2f)); record()
        pass(10_000); stop()
        val drive = store.list().single()
        val kept = linesOf(drive.id).map { it.text }
        assertTrue("${kept.size}", kept.size > 20_000)
        // exactly what the board sent, round and round, with nothing left out
        fun sent(from: Int) = kept.indices.all { kept[it] == capture[(from + it) % capture.size].text }
        assertTrue("a message is missing", capture.indices.any(::sent))
        assertTrue("${drive.gaps}", drive.gaps.isEmpty())
        assertEquals(0, recorder.snapshot().errors)
    }

    @Test fun clockChangeDuringADriveChangesNothing() {
        attach(sim()); record(); pass(2_000)
        wall -= 7_200_000
        pass(2_000); stop()
        val times = linesOf(store.list().single().id).map { it.tMs }
        assertEquals(times.sorted(), times)
        assertTrue(times.last() in 3_900..4_000)
    }

    @Test fun cablePulledAndReturned() {
        val first = sim()
        attach(first); record(); pass(3_000)
        first.unplug()
        eventually("paused") { recorder.state.value.link == Link.NONE && recorder.state.value.paused }
        assertTrue("still the same drive", recorder.state.value.recording)
        clock.ms += 10_000; limit = clock.ms
        attach(sim()); pass(2_000)
        assertFalse(recorder.state.value.paused)
        stop()
        val info = store.list().single()
        val gap = info.gaps.single()
        assertEquals("cable", gap.why)
        assertTrue("$gap", gap.toMs - gap.fromMs in 10_000..10_600)
        assertTrue(info.lengthMs > 15_000)
    }

    @Test fun aSendThatFailsIsNamedInTheDrive() {
        val first = sim()
        attach(first); record(); pass(3_000)
        first.failWrites()
        limit = clock.ms + 5_000
        eventually("paused") { recorder.state.value.paused }
        limit = clock.ms
        attach(sim()); pass(2_000); stop()
        assertEquals("send failed", store.list().single().gaps.single().why)
    }

    @Test fun cableNeverReturned() {
        val board = sim()
        attach(board); record(); pass(1_000); board.unplug()
        eventually("paused") { recorder.state.value.paused }
        clock.ms += 61_000
        eventually("ended") { !recorder.state.value.recording }
        assertTrue(store.list().single().ended)
    }

    @Test fun accidentalStopContinuesTheSameDrive() {
        attach(sim()); record(); pass(2_000); stop(); pass(5_000); record(); pass(2_000); stop()
        val info = store.list().single()
        assertEquals("stopped", info.gaps.single().why)
        assertTrue("${info.lengthMs}", info.lengthMs in 8_900..9_100)
    }

    @Test fun silentCarEndsTheDrive() {
        val board = sim()
        attach(board); record(); pass(1_000)
        board.silence(true); pass(3_000)
        assertEquals(Link.SILENT, recorder.state.value.link)
        pass(58_000)
        eventually("ended") { !recorder.state.value.recording }
    }

    @Test fun oneReaderOnly() {
        val reading = Collections.synchronizedList(mutableListOf<String>())
        class Watched(val name: String, val inner: SimBoard) : BoardPort by inner {
            @Volatile var closed = false
            override fun read(buffer: ByteArray, timeoutMs: Int): Int { reading += name; return inner.read(buffer, timeoutMs) }
            override fun close() { closed = true; inner.close() }
        }
        val a = Watched("a", sim()); val b = Watched("b", sim())
        attach(a)
        attach(b); pass(1_000)
        assertTrue(a.closed)
        val firstB = reading.indexOf("b")
        assertFalse("a was read after b", "a" in reading.toList().drop(firstB))
    }

    @Test fun oneReaderOnlyAfterLettingGoToo() {
        val open = java.util.concurrent.atomic.AtomicInteger()
        var most = 0
        fun slow(): BoardPort {
            val inner = sim()
            return object : BoardPort by inner {
                init { synchronized(open) { most = maxOf(most, open.incrementAndGet()) } }
                override fun close() { Thread.sleep(20); inner.close(); open.decrementAndGet() }
            }
        }
        repeat(5) { recorder.attach { slow() }; eventually("heard") { recorder.state.value.link == Link.LISTENING || run { limit += 50; false } }; recorder.detach() }
        assertEquals(1, most)
    }

    @Test fun demoIsNeverJoinedToARealDrive() {
        attach(sim()); record(); pass(2_000); stop()
        attach(sim(), demo = true); record(); pass(2_000); stop()
        assertEquals(listOf(false, true), store.list().sortedBy { it.id }.map { it.demo })
        assertTrue(store.list().all { it.gaps.isEmpty() })
    }

    @Test fun coachDoesNotHearTheSample() {
        val heard = java.util.concurrent.atomic.AtomicInteger()
        recorder.coach = object : CarListener {
            override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) { heard.incrementAndGet() }
        }
        attach(sim(), demo = true); pass(2_000)
        assertEquals(0, heard.get())
        attach(sim()); pass(2_000)
        assertTrue(heard.get() > 1_000)
    }

    @Test fun replugWhileRecordingDoesNotStartASecondDrive() {
        attach(sim()); record(); pass(500)
        repeat(5) { attach(sim()); pass(100) }
        stop()
        assertEquals(1, store.list().size)
    }

    @Test fun markIsStamped() {
        attach(sim()); recorder.mark(); record(); pass(4_000); recorder.mark(); pass(1_000); stop()
        val mark = store.marks(store.list().single().id).single()
        assertEquals("you" to "button", mark.by to mark.kind)
        assertTrue("$mark", mark.tMs in 3_900..4_100)
        assertEquals(1, recorder.flags().size)
    }

    @Test fun stateChangesAreRare() {
        attach(sim())
        val seen = Collections.synchronizedList(mutableListOf<RecorderState>())
        val scope = CoroutineScope(Dispatchers.Default)
        scope.launch { recorder.state.collect { seen += it } }
        pass(60_000)
        scope.cancel()
        assertTrue("$seen", seen.size <= 2)
    }

    @Test fun wrongAndOldBoards() {
        recorder.attach { SimBoard(capture, clock, version = "V1010", wait = { clock.ms += it }) }
        eventually("too old") { recorder.state.value.link == Link.TOO_OLD }
        val mute = object : BoardPort {
            override fun read(buffer: ByteArray, timeoutMs: Int): Int { clock.ms += timeoutMs; return 0 }
            override fun write(bytes: ByteArray) = Unit
            override fun close() = Unit
        }
        recorder.attach { mute }
        eventually("not ours") { recorder.state.value.link == Link.NOT_OUR_BOARD }
        recorder.record(); recorder.settle()
        assertFalse(recorder.state.value.recording)
    }

    @Test fun storageThatFailsIsSaidNotHidden() {
        val broken = Recorder(DriveStore(File(folder.newFile("not-a-folder"), "x"), "0.1") { free }, verna, clock, { wall })
        try {
            broken.attach { sim() }; limit += 500
            eventually("listening") { broken.state.value.link == Link.LISTENING }
            broken.record()
            eventually("said so") { broken.state.value.storageFailed }
            assertFalse(broken.state.value.recording)
        } finally { broken.shutdown() }
    }

    @Test fun afterAStorageFailureRecordStartsANewDrive() {
        attach(sim()); record(); pass(1_000); stop(); pass(61_000)
        folder.root.setWritable(false)
        recorder.record()
        eventually("failed") { recorder.state.value.storageFailed }
        folder.root.setWritable(true)
        wall += 1_000
        record(); pass(1_000); stop()
        assertEquals(2, store.list().size)
        assertTrue(store.list().all { it.gaps.isEmpty() })
    }

    @Test fun driveLeftOpenByACrashIsClosedOnStart() {
        store.create(1, 1011, demo = false).frame(0, "t1230".toByteArray(), 5)
        recorder.settle()
        eventually("repaired") { store.list().single().ended }
    }

    @Test fun theSampleIsLabelledOnStorageToo() {
        attach(sim(), demo = true); record(); pass(2_000)
        assertTrue(recorder.state.value.demo && recorder.state.value.demoDrive)
        stop()
        assertTrue(store.list().single().demo)
    }

    @Test fun boardErrorWhileWritingIsAnUnplug() {
        val board = sim()
        val flaky = object : BoardPort by board {
            @Volatile var broken = false
            override fun write(bytes: ByteArray) { if (broken) throw IOException("pipe") else board.write(bytes) }
        }
        attach(flaky); flaky.broken = true; limit += 3_000
        eventually("gone") { recorder.state.value.link == Link.NONE }
    }
}
