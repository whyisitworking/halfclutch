package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardSession
import dev.cardiag.board.FakeClock
import dev.cardiag.board.SimBoard
import dev.cardiag.board.SimCar
import dev.cardiag.board.TimedLine
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.lines
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveStats
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStatus
import dev.cardiag.scan.ScanStore
import kotlinx.coroutines.flow.MutableStateFlow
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

/** Drives that keep asking for what a scan found (design §3): the recorder, a pretend board at V1015 and a pretend car. */
class DriveAskingTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val noHanging: Timeout = Timeout.seconds(180)
    private val verna = CarProfile.verna()
    private val clock = FakeClock(1_000_000)
    @Volatile private var limit = clock.ms
    private val wall = 1_797_616_209_055L
    private val drives get() = DriveStore(File(folder.root, "drives"), "0.1") { Long.MAX_VALUE }
    private val scans get() = ScanStore(File(folder.root, "scans"), clock)
    private val recorder by lazy { Recorder(drives, verna, clock, { wall + clock.ms }, scans) }

    /** The car in the profile: each of its ids every 50 ms, standing still, its engine at [rpm]. */
    private val broadcast = object : AbstractList<TimedLine>() {
        override val size = verna.ids.size * 20
        override fun get(index: Int): TimedLine {
            val id = verna.ids[index % verna.ids.size]
            val data = IntArray(8)
            if (id == ENGINE_SPEED_ID) { data[2] = (rpm * 4) and 0xFF; data[3] = (rpm * 4) shr 8 }
            return TimedLine(index / verna.ids.size * 50L, "t%03X8".format(id) + data.joinToString("") { "%02X".format(it) })
        }
    }
    @Volatile private var rpm = 0

    private val vin = "KMHCT41DAEU123456".map { it.code }.toIntArray()
    private val car = SimCar().apply {
        module(0x7E0).apply {
            answer("2101", 0x61, 0x01, *IntArray(20) { it })
            answer("0105", 0x41, 0x05, 0x7B)
            answer("1A90", 0x5A, 0x90, *vin)
            // long replies that take their time: frames spread over 850 ms, and over 2 s (bytes from 0x80: no piece of the VIN)
            slow("2102", 850, 0x61, 0x02, *IntArray(LONG) { 0x80 + it })
            slow("2103", 2_000, 0x61, 0x03, *IntArray(LONG) { 0x80 + it })
            refuseTheRest(0x12)
        }
    }

    private fun board(openAfterMs: Long = 3_000) = SimBoard(
        broadcast, clock, version = "V1015", car = car.asBoardCar, openAfterMs = openAfterMs,
        wait = { if (clock.ms < limit && recorder.backlog < 10_000) clock.ms += it else Thread.sleep(1) },
    )

    private fun eventually(what: String, test: () -> Boolean) {
        val deadline = System.nanoTime() + 60_000_000_000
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

    private fun until(what: String, mostMs: Long = 60_000, test: () -> Boolean) {
        val end = limit + mostMs
        while (!test()) {
            if (limit >= end) throw AssertionError("not within $mostMs ms: $what")
            pass(100)
        }
    }

    /** Passes [ms] a tenth of a second at a time, so that the clerks keep up with the reader. */
    private fun steps(ms: Long) = repeat((ms / 100).toInt()) { pass(100) }

    private fun attach(port: SimBoard) {
        recorder.attach { port }
        limit += 500
        eventually("listening") { recorder.state.value.link == Link.LISTENING }
        pass(11_000)
    }

    private fun record() { recorder.record(); eventually("recording") { recorder.state.value.recording } }
    /** Stops the drive, and lets the reader see that it ended. */
    private fun stop() { recorder.stop(); eventually("stopped") { !recorder.state.value.recording }; steps(300) }
    private fun requests(b: SimBoard) = b.written.filter { it.startsWith("t") }
    private fun newestDrive(): DriveInfo = drives.list().first()

    /** The car scanned with the engine off and at idle, both done. */
    private fun scanned(slow: Boolean = false) {
        val store = scans
        val key = store.carFor(verna.ids.toSet())
        for ((i, engine) in listOf(ScanEngine.OFF, ScanEngine.RUNNING).withIndex()) {
            val w = store.create(ScanInfo("", key, wall + i, engine, firstCheck = FirstCheck.Passed, status = ScanStatus.Done))
            fun row(to: Int, payload: IntArray, reply: IntArray) = w.answer(
                Answer(Request.of(to, *payload)!!, Outcome.ANSWERED, null, reply.size, ByteArray(reply.size) { reply[it].toByte() }, 10, to + 8),
            )
            row(0x7E0, intArrayOf(0x01, 0x00), intArrayOf(0x41, 0x00, 0x08, 0, 0, 0))
            row(0x7E0, intArrayOf(0x01, 0x05), intArrayOf(0x41, 0x05, 0x7B + i))
            row(0x7E0, intArrayOf(0x1A, 0x90), intArrayOf(0x5A, 0x90, *vin))
            row(0x7E0, intArrayOf(0x21, 0x01), intArrayOf(0x61, 0x01, *IntArray(20) { it }))
            if (slow) for (block in listOf(0x02, 0x03)) row(0x7E0, intArrayOf(0x21, block), intArrayOf(0x61, block, *IntArray(LONG) { 0x80 + it + i }))
            w.close()
        }
    }

    @After fun end() { limit += 1_000; recorder.shutdown() }

    @Test fun aDriveAsksForWhatTheScanFoundAndKeepsTheReplies() {
        scanned()
        val b = board()
        attach(b)
        assertFalse("nothing is asked before a drive", "O" in b.written)
        record()
        steps(5_000)
        stop()
        assertTrue("O" in b.written)
        val sent = requests(b)
        assertTrue("${sent.size}", sent.size > 20)
        assertEquals(setOf("t7E080221010000000000", "t7E080201050000000000"), sent.toSet())
        assertTrue("listening only again", b.written.lastIndexOf("L") > b.written.indexOfLast { it.startsWith("t") })
        val drive = newestDrive()
        val raw = drives.lines(drive.id).map { it.second }
        assertTrue("the requests", raw.any { it == "t7E080221010000000000" })
        assertTrue("a whole long reply", raw.any { it.startsWith("t7E881016") } && raw.any { it.startsWith("t7E8821") })
        assertTrue("a short reply", raw.any { it.startsWith("t7E8803410") })
        val asking = checkNotNull(drive.asking)
        assertTrue(asking.on)
        assertNull(asking.stoppedWhy)
        assertTrue("$asking", asking.sent > 20)
        assertTrue("$asking", asking.answered >= asking.sent - 1)
        assertEquals(0, asking.missed)
        assertTrue("$asking", asking.perSecond > 5f)
    }

    /** The board's flow control for each long reply is echoed on the engine's request id: asking goes on regardless. */
    @Test fun aDriveKeepsAskingAfterLongReplies() {
        scanned()
        val b = board()
        attach(b)
        record()
        steps(5_000)
        stop()
        val raw = drives.lines(newestDrive().id).map { it.second }
        val flowControls = raw.count { it == "t7E083000000000000000" }
        assertTrue("$flowControls", flowControls > 5)
        val long = requests(b).count { it == "t7E080221010000000000" }
        assertTrue("$long", long > 5)
        val asking = checkNotNull(newestDrive().asking)
        assertTrue(asking.on)
        assertEquals(0, asking.missed)
        assertTrue("$asking", asking.answered >= asking.sent - 1)
    }

    @Test fun aCarNeverScannedIsNotAsked() {
        val b = board()
        attach(b)
        record()
        steps(5_000)
        stop()
        assertFalse("O" in b.written)
        assertTrue(requests(b).isEmpty())
        assertNull(newestDrive().asking)
    }

    @Test fun aBoardFaultWithTheBusAliveEndsAskingAndTwoInARowTurnItOffForTheCar() {
        scanned()
        val b = board()
        attach(b)
        val key = scans.carFor(verna.ids.toSet())
        repeat(2) { drive ->
            val earlier = requests(b).size
            record()
            until("asking") { requests(b).size > earlier }
            b.status = 0x80
            steps(5_000)
            val listening = b.written.lastIndexOf("L")
            assertTrue("listening only after the fault", listening > b.written.indexOfLast { it.startsWith("t") })
            val before = requests(b).size
            steps(3_000)
            assertEquals("nothing more is asked in this drive", before, requests(b).size)
            stop()
            val asking = newestDrive().asking!!
            assertFalse(asking.on)
            assertEquals("board fault", asking.stoppedWhy)
            assertEquals("drive ${drive + 1}", drive == 1, scans.askingOff(key))
            pass(61_000) // the next Record is a new drive
        }
        val opened = b.written.count { it == "O" }
        val sent = requests(b).size
        record()
        steps(5_000)
        stop()
        assertEquals("off for the car", opened, b.written.count { it == "O" })
        assertEquals(sent, requests(b).size)
        val asking = newestDrive().asking!!
        assertFalse(asking.on)
        assertEquals("off for this car", asking.stoppedWhy)
    }

    @Test fun aFaultAsTheBusGoesQuietIsNotCounted() {
        scanned()
        val b = board()
        attach(b)
        record()
        until("asking") { requests(b).isNotEmpty() }
        b.status = 0x80
        b.silence(true)
        steps(1_500)
        b.silence(false)
        steps(5_000)
        // the board takes `O` again only once it has heard the car steadily for 3 s after the quiet: asked until it does
        assertTrue("opened again after the fault", b.written.count { it == "O" } >= 2)
        val afterFault = b.written.lastIndexOf("O")
        assertTrue("listening only in between", "L" in b.written.subList(b.written.indexOf("O"), afterFault))
        assertTrue("asked again after the quiet", b.written.drop(afterFault).count { it.startsWith("t") } > 10)
        stop()
        val asking = newestDrive().asking!!
        assertTrue(asking.on)
        assertNull(asking.stoppedWhy)
        assertFalse(scans.askingOff(scans.carFor(verna.ids.toSet())))
    }

    @Test fun aFaultAsTheEngineStartsIsNotCounted() {
        scanned()
        val b = board()
        attach(b)
        record()
        until("asking") { requests(b).isNotEmpty() }
        rpm = 800
        b.status = 0x80
        steps(5_000)
        // the board takes `O` again only once it has heard the car steadily for 3 s after the quiet: asked until it does
        assertTrue("opened again after the fault", b.written.count { it == "O" } >= 2)
        val afterFault = b.written.lastIndexOf("O")
        assertTrue("asked again", b.written.drop(afterFault).count { it.startsWith("t") } > 10)
        stop()
        val asking = newestDrive().asking!!
        assertTrue(asking.on)
        assertNull(asking.stoppedWhy)
    }

    @Test fun slowLongRepliesAreAnsweredNotMissed() {
        scanned(slow = true)
        val b = board()
        attach(b)
        record()
        until("asking") { "O" in b.written }
        steps(20_000)
        stop()
        val sent = requests(b)
        assertTrue("the slow ones were asked", sent.count { it.startsWith("t7E0802210300") } >= 2)
        val raw = drives.lines(newestDrive().id).map { it.second }
        // 60 bytes: a first frame and eight consecutive frames, the last numbered 8
        assertTrue("the slowest reply came whole", raw.any { it.startsWith("t7E8828") })
        val asking = newestDrive().asking!!
        assertEquals("$asking", 0, asking.missed)
        assertTrue("$asking", asking.on)
        assertTrue("$asking", asking.answered >= asking.sent - 1)
    }

    /** A module whose replies always stop part-way still answers: never a miss, so asking does not back off. */
    @Test fun aModuleThatAlwaysCutsShortIsNotMissed() {
        car.module(0x7D0).cutShort("2104", 0x61, 0x04, *IntArray(20) { 0x80 + it })
        val store = scans
        val w = store.create(ScanInfo("", store.carFor(verna.ids.toSet()), wall, ScanEngine.OFF, firstCheck = FirstCheck.Passed, status = ScanStatus.Done))
        w.answer(Answer(Request.of(0x7D0, 0x21, 0x04)!!, Outcome.ANSWERED, null, 22, ByteArray(22) { it.toByte() }, 10, 0x7D8))
        w.close()
        val b = board()
        attach(b)
        record()
        until("asking") { "O" in b.written }
        steps(30_000)
        stop()
        val asking = newestDrive().asking!!
        assertTrue("$asking", asking.sent >= 12)
        assertEquals("$asking", 0, asking.missed)
        assertTrue("$asking", asking.on)
        assertNull("$asking", asking.stoppedWhy)
        // answered, but each cut short: counted apart, so a lost flow control stays visible
        assertTrue("$asking", asking.cutShort >= asking.answered - 1 && asking.cutShort > 0)
    }

    /** A board that does not take `O` for 10 s: the drive stops asking for now, listens only, and tries again later. */
    @Test fun aBoardNotReadyToAskIsTriedAgainLater() {
        scanned()
        val b = board(openAfterMs = Long.MAX_VALUE / 4)
        attach(b)
        record()
        until("asking") { "O" in b.written }
        steps(12_000)
        assertEquals("L", b.written.last { it == "L" || it == "O" })
        val opens = b.written.count { it == "O" }
        steps(30_000)
        assertEquals("not tried meanwhile", opens, b.written.count { it == "O" })
        assertEquals("paused: board not ready", newestDriveAsking()?.stoppedWhy) // the notes are saved every 5 s
        steps(35_000)
        assertTrue("tried again", b.written.count { it == "O" } > opens)
        assertTrue(requests(b).isEmpty())
        stop()
    }

    private fun newestDriveAsking() = drives.list().first().asking

    /** A drive whose cable came out and never came back still ends the run of faulted drives if it was still asking. */
    @Test fun aGoodDriveEndingByUnplugBreaksTheRunOfFaults() {
        scanned()
        val key = scans.carFor(verna.ids.toSet())
        var b = board()
        attach(b)
        fun faultedDrive() {
            val earlier = requests(b).size
            record()
            until("asking") { requests(b).size > earlier }
            b.status = 0x80
            steps(5_000)
            stop()
            assertEquals("board fault", newestDrive().asking!!.stoppedWhy)
            steps(61_000)
        }
        faultedDrive()
        // a good drive, ended by the cable coming out for good
        val earlier = requests(b).size
        record()
        until("asking") { requests(b).size > earlier }
        steps(2_000)
        b.unplug()
        eventually("unplugged") { recorder.state.value.link == Link.NONE }
        clock.ms += 61_000; limit = clock.ms
        eventually("the drive ended") { !recorder.state.value.recording }
        assertTrue(newestDrive().asking!!.on)
        b = board()
        attach(b)
        faultedDrive()
        assertFalse("one faulted drive since the good one", scans.askingOff(key))
    }

    @Test fun aScanStopsTheDrivesAsking() {
        scanned()
        val b = board()
        attach(b)
        record()
        until("asking") { requests(b).isNotEmpty() }
        recorder.startScan()
        until("the scan asks") { requests(b).any { !it.startsWith("t7E080221") && !it.startsWith("t7E080201") } }
        assertFalse("the drive ended", recorder.state.value.recording)
        recorder.pauseScan()
        until("paused") { !recorder.scan.value.running }
    }

    // ---- the lane alone, behind one that takes the board at the worst moment

    /** Takes the board for 300 ms: at once, or from the [retake] look at it. */
    private inner class Ahead : BoardAsking.Lane {
        private var until = 0L
        private var from = 0L
        /** Looks still to come before it takes the board; 0 when it has, or is not to. */
        var looks = 0
            private set
        fun take(): Long { until = clock.ms + 300; return until }
        /** Takes it at the [look]th time a lane asks, counted from [fromMs]. */
        fun retake(look: Int, fromMs: Long) { looks = look; from = fromMs }
        override fun wants(): Boolean {
            if (clock.ms >= until && looks > 0 && clock.ms >= from && --looks == 0) take()
            return clock.ms < until
        }
        override fun tick() = Unit
        override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) = Unit
        override fun onStatus(flags: Int) = Unit
        override fun yielded() = Unit
        override fun notReady() = Unit
    }

    /** Runs a drive's asking for [ms] behind [ahead], [script] after each turn, and [settled] once the car's ids are; fails if a turn throws. */
    private fun alone(ahead: Ahead, ms: Long, settled: () -> Unit = {}, script: (Long, SimBoard) -> Unit = { _, _ -> }): SimBoard {
        val b = SimBoard(broadcast, clock, version = "V1015", car = car.asBoardCar, openAfterMs = 0, wait = { clock.ms += it })
        val stats = LiveStats(verna, LineHistory(), clock)
        val scanClerk = ScanClerk(scans, clock, { wall }, ScanStates()).also { it.start() }
        val state = MutableStateFlow(RecorderState())
        val driveClerk = DriveClerk(drives, clock, { wall + clock.ms }, state).also { it.start() }
        driveClerk.plugged(1015, demo = false)
        driveClerk.record()
        driveClerk.settle()
        val board = BoardAsking(clock)
        val asking = DriveAsking(stats, scanClerk, driveClerk, { state.value.driveId }, board, clock)
        board.add(ahead)
        board.add(asking)
        val session = BoardSession(b, clock)
        session.open()
        board.attached(session)
        asking.attached(session)
        val start = clock.ms
        try {
            session.run(object : BoardListener {
                override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                    stats.onFrame(id, data, length, line, lineLength)
                    board.onFrame(id, data, length, line, lineLength)
                }
                override fun onReply(text: String) { if (text == "z") board.accepted() }
                override fun onRefused() { board.refused() }
                override fun onDamaged() = Unit
            }, board::onStatus) {
                board.tick()
                if (requests(b).isEmpty()) scanClerk.settle() // the drive's questions come at the next turn
                if (stats.broadcastIds() != null) settled()
                script(clock.ms - start, b)
                if (clock.ms - start >= ms) session.stop()
            }
        } finally {
            scanClerk.quit()
            driveClerk.quit()
        }
        return b
    }

    /** Refused the board at any look on the way to its first question, the drive asks when the board is free. */
    @Test fun aDriveRefusedTheBoardAsItStartsAsksLater() {
        scanned()
        for (look in 1..5) {
            val ahead = Ahead()
            var armed = false
            // the ids have just settled and the clerk has the drive's questions ready: the next turn opens the board
            val b = alone(ahead, 13_000, settled = { if (!armed) { armed = true; ahead.retake(look, clock.ms) } })
            assertEquals("look $look came", 0, ahead.looks)
            assertTrue("look $look: ${requests(b).size}", requests(b).size > 10)
        }
    }

    /** The same as it takes the board back after lending it. */
    @Test fun aDriveRefusedTheBoardAsItTakesItBackGoesOnLater() {
        scanned()
        for (look in 1..5) {
            val ahead = Ahead()
            var before = 0
            val b = alone(ahead, 15_000) { t, b ->
                if (t >= 12_000 && before == 0) { before = requests(b).size; ahead.retake(look, ahead.take()) }
            }
            assertTrue("the drive asked before", before > 5)
            assertEquals("look $look came", 0, ahead.looks)
            assertTrue("look $look: ${requests(b).size - before}", requests(b).size - before > 10)
        }
    }

    /** The same as it opens the board again after a fault that was the bus going quiet. */
    @Test fun aDriveRefusedTheBoardAfterAFaultGoesOnLater() {
        scanned()
        val paces = ArrayList<Float>()
        for (look in 1..5) {
            val ahead = Ahead()
            var quietAt = -1L
            var before = 0
            val b = alone(ahead, 20_000) { t, b ->
                if (t >= 12_000 && quietAt < 0) { quietAt = t; b.status = 0x80; b.silence(true) }
                if (quietAt >= 0 && t >= quietAt + 1_800) b.silence(false)
                // the second L: the drive has just heard of the fault, and judges it 3 s from now
                if (before == 0 && b.written.count { it == "L" } == 2) { before = requests(b).size; ahead.retake(look, clock.ms + 3_000) }
            }
            assertTrue("faulted", before > 5)
            assertEquals("look $look came", 0, ahead.looks)
            assertTrue("look $look: ${requests(b).size - before}", requests(b).size - before > 10)
            paces += checkNotNull(newestDrive().asking).perSecond
        }
        // the time it asked is counted once, whenever it was refused
        assertTrue("$paces", paces.max() < paces.min() * 1.15f)
    }

    private companion object {
        const val ENGINE_SPEED_ID = 0x316
        /** Bytes after the service and block of a slow reply: 60 in all, a first frame and eight more. */
        const val LONG = 58
    }
}
