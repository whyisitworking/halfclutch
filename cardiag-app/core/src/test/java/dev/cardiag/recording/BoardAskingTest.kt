package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Questions
import dev.cardiag.asking.Request
import dev.cardiag.board.BoardListener
import dev.cardiag.board.BoardPort
import dev.cardiag.board.BoardSession
import dev.cardiag.board.FakeClock
import dev.cardiag.board.OpenResult
import dev.cardiag.board.SimBoard
import dev.cardiag.board.SimCar
import dev.cardiag.board.TimedLine
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStatus
import dev.cardiag.scan.ScanStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.File

/** The one owner of the board's asking, with lanes of its own on a pretend V1015 board, and with the recorder's. */
class BoardAskingTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val noHanging: Timeout = Timeout.seconds(120)
    private val clock = FakeClock(1_000_000)

    /** A car message every 50 ms, and, if [ownId], one from 0x7E0 as well, an id the car uses itself. */
    private fun traffic(ownId: Boolean = false) = (0 until 20).flatMap { i ->
        listOf(TimedLine(i * 50L, "t31680000000000000000")) +
            if (ownId && i == 0) listOf(TimedLine(i * 50L + 1, "t7E080000000000000000")) else emptyList()
    }

    private val car = SimCar().apply {
        module(0x7E0).apply { answer("0105", 0x41, 0x05, 0x7B) }
        module(0x7E1).apply { answer("0105", 0x41, 0x05, 0x50) }
    }

    private fun sim(openAfterMs: Long = 0, ownId: Boolean = false) =
        SimBoard(traffic(ownId), clock, version = "V1015", wait = { clock.ms += it }, car = car.asBoardCar, openAfterMs = openAfterMs)

    /** Answers BEL to [refuse] instead of passing it to the board, as a board's guard does. */
    private class Refusing(private val board: SimBoard, private val refuse: String) : BoardPort by board {
        private var bels = 0
        override fun write(bytes: ByteArray) {
            if (String(bytes, Charsets.US_ASCII) == "$refuse\r") bels++ else board.write(bytes)
        }
        override fun read(buffer: ByteArray, timeoutMs: Int): Int {
            if (bels == 0) return board.read(buffer, timeoutMs)
            bels--
            buffer[0] = 7
            return 1
        }
    }

    /** A lane that asks [to] for 0105 again and again while [wanted], keeping every answer. */
    private class TestLane(private val board: BoardAsking, private val to: Int) : BoardAsking.Lane, Questions {
        var wanted = false
        var holding = false
            private set
        val answers = ArrayList<Answer>()
        val events = ArrayList<String>()

        override fun wants() = wanted
        override fun tick() {
            if (wanted && !holding && board.mayAsk(this)) { board.open(this, this); holding = true }
            if (!wanted && holding) { board.close(this); holding = false }
            if (holding && board.ready()) board.asker?.tick()
        }
        override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
            if (holding) board.asker?.onFrame(id, data, length)
        }
        var faults = 0
        var faultAt = 0L
        private var start = -1L
        override fun onStatus(flags: Int) {
            if (start < 0) start = clock()
            if (holding && flags and BoardSession.TX_FAULT != 0) { faults++; faultAt = clock() - start }
        }
        override fun yielded() { holding = false; events += "yielded" }
        override fun notReady() { events += "not ready at ${clock()}"; wanted = false; board.close(this); holding = false }

        var clock: () -> Long = { 0 }
        override fun next(): Request? = Request.of(to, 0x01, 0x05)
        override fun answered(answer: Answer) { answers += answer }
        override val waitMs = 500
    }

    private var errors = 0

    /** Runs [port] for [ms] on this thread, [script] after each turn with the time since the start. */
    private fun run(port: BoardPort, board: BoardAsking, ms: Long, script: (Long) -> Unit = {}) {
        val session = BoardSession(port, clock)
        assertEquals(OpenResult.Ready(1015), session.open())
        board.attached(session)
        val start = clock.ms
        session.run(object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) =
                board.onFrame(id, data, length, line, lineLength)
            override fun onReply(text: String) { if (text == "z") board.accepted() }
            override fun onRefused() { if (!board.refused()) errors++ }
            override fun onDamaged() = Unit
        }, board::onStatus) {
            board.tick()
            script(clock.ms - start)
            if (clock.ms - start >= ms) session.stop()
        }
        board.detached()
    }

    /** `O` and `L` after the session opened the board. */
    private fun opensAndCloses(b: SimBoard) = b.written.drop(4).filter { it == "O" || it == "L" }

    private fun lanes(vararg to: Int): Pair<BoardAsking, List<TestLane>> {
        val board = BoardAsking(clock)
        val lanes = to.map { TestLane(board, it).also { l -> l.clock = clock; board.add(l) } }
        return board to lanes
    }

    @Test fun eachLaneTakingTheBoardOpensItOnceAndALaneThatYieldsSendsLBeforeTheNextSendsO() {
        val b = sim()
        val (board, l) = lanes(0x7E0, 0x7E1)
        val (first, second) = l
        second.wanted = true
        run(b, board, 3_000) { t ->
            first.wanted = t in 1_000 until 2_000
        }
        assertEquals(listOf("O", "L", "O", "L", "O"), opensAndCloses(b))
        assertEquals(listOf("yielded"), second.events)
        assertTrue(first.events.isEmpty())
        assertTrue("${first.answers.size}", first.answers.size > 5 && first.answers.all { it.outcome == Outcome.ANSWERED })
        assertTrue("${second.answers.size}", second.answers.size > 5)
    }

    /** The D55 shape: a lane added ahead of another takes the board first, and the one behind waits for it. */
    @Test fun aLaneAheadTakesTheBoardFirst() {
        val b = sim()
        val (board, l) = lanes(0x7E1, 0x7E0)
        val (ahead, behind) = l
        ahead.wanted = true
        behind.wanted = true
        run(b, board, 1_000)
        assertEquals(listOf("O"), opensAndCloses(b))
        assertTrue(behind.answers.isEmpty())
        assertTrue(b.written.filter { it.startsWith("t") }.all { it.startsWith("t7E1") })
        assertTrue(ahead.answers.isNotEmpty())
    }

    /**
     * A lane is made to yield only for a lane ahead of it, so the first lane (the scan, until D55) never is: a lane
     * behind cannot open the board over it, and a lane behind wanting it changes nothing.
     */
    @Test fun theFirstLaneIsNeverMadeToYield() {
        val b = sim()
        val (board, l) = lanes(0x7E0, 0x7E1)
        val (first, second) = l
        first.wanted = true
        run(b, board, 1_000) { t ->
            second.wanted = t >= 300
            if (t >= 500) assertEquals("not over the first lane", false, board.open(second, second))
        }
        assertTrue(first.events.isEmpty())
        assertTrue("it goes on asking", first.answers.size > 10 && first.answers.all { it.outcome == Outcome.ANSWERED })
        assertEquals(listOf("O"), opensAndCloses(b))
        assertTrue(second.answers.isEmpty())
    }

    /** A scan pressed just as a lane behind opens the board: the lane is told no, and the reader goes on. */
    @Test fun aLaneAheadPressedAtThatMomentKeepsTheBoardFromTheOneBehind() {
        val b = sim()
        val (board, l) = lanes(0x7E0, 0x7E1)
        val (first, second) = l
        var opened: Boolean? = null
        run(b, board, 1_000) { t ->
            if (opened == null && t >= 300) {
                assertTrue(board.mayAsk(second))
                first.wanted = true
                opened = board.open(second, second)
            }
        }
        assertEquals(false, opened)
        assertTrue(first.answers.isNotEmpty() && second.answers.isEmpty())
        assertEquals(listOf("O"), opensAndCloses(b))
    }

    /** The board tells of a fault at its next flags, perhaps to the lane that has it by then. */
    @Test fun aFaultFromTheLaneBeforeIsNotTheNextOnes() {
        val b = sim()
        val (board, l) = lanes(0x7E0, 0x7E1)
        val (first, second) = l
        second.wanted = true
        val faultsAt = ArrayDeque(listOf(1_490L, 2_300L))
        run(b, board, 4_500) { t ->
            first.wanted = t in 1_000 until 1_500
            if (faultsAt.isNotEmpty() && t >= faultsAt.first()) { faultsAt.removeFirst(); b.status = BoardSession.TX_FAULT }
        }
        assertEquals("only its own", 1, second.faults)
        assertTrue("${second.faultAt}", second.faultAt > 2_000)
    }

    @Test fun zAndBelReachTheLaneThatAsks() {
        val refused = Request.of(0x7E0, 0x01, 0x05)!!.slcan()
        val b = sim()
        val (board, l) = lanes(0x7E0, 0x7E1)
        val (first, second) = l
        second.wanted = true
        run(Refusing(b, refused), board, 2_000) { t -> first.wanted = t >= 1_000 }
        // the second lane's requests were each taken ("z"), so the BEL is the first lane's request, settled as never sent
        assertTrue(second.answers.size > 5 && second.answers.all { it.outcome == Outcome.ANSWERED })
        assertTrue(first.answers.isNotEmpty())
        assertTrue(first.answers.all { it.outcome == Outcome.NOT_SENT && it.code == Answer.REFUSED_BY_BOARD })
        assertEquals(0, errors)
    }

    /** The asker hears the car while no lane asks: an id the car uses itself is never asked later. */
    @Test fun theAskerHearsEveryFrameWithNoLaneAsking() {
        val b = sim(ownId = true)
        val (board, l) = lanes(0x7E0)
        val lane = l.single()
        run(b, board, 2_000) { t -> lane.wanted = t >= 1_500 }
        assertTrue(lane.answers.isNotEmpty())
        assertTrue(lane.answers.all { it.outcome == Outcome.NOT_SENT && it.code == null })
        assertTrue(b.written.none { it.startsWith("t7E0") })
    }

    @Test fun aBoardThatDoesNotTakeOTellsTheLaneHoldingItAfter10s() {
        val b = sim(openAfterMs = Long.MAX_VALUE / 4)
        val (board, l) = lanes(0x7E0)
        val lane = l.single()
        lane.wanted = true
        val start = clock.ms
        run(b, board, 15_000)
        assertEquals(1, lane.events.size)
        val at = lane.events.single().removePrefix("not ready at ").toLong() - start
        assertTrue("$at", at in BoardAsking.NOT_READY_MS..BoardAsking.NOT_READY_MS + 200)
        assertEquals("L", opensAndCloses(b).last())
        assertTrue(lane.answers.isEmpty())
    }

    // ---- with the recorder's own lanes

    private val verna = CarProfile.verna()
    @Volatile private var limit = clock.ms
    private val wall = 1_797_616_209_055L
    private val drives get() = DriveStore(File(folder.root, "drives"), "0.1") { Long.MAX_VALUE }
    private val scans get() = ScanStore(File(folder.root, "scans"), clock)
    private val recorder by lazy { Recorder(drives, verna, clock, { wall + clock.ms }, scans) }

    /** The car in the profile: each of its ids every 50 ms, standing still, its engine off. */
    private val broadcast = object : AbstractList<TimedLine>() {
        override val size = verna.ids.size * 20
        override fun get(index: Int) = TimedLine(index / verna.ids.size * 50L, "t%03X8".format(verna.ids[index % verna.ids.size]) + "00".repeat(8))
    }

    private val verna7E0 = SimCar().apply {
        module(0x7E0).apply {
            answer("0105", 0x41, 0x05, 0x7B)
            refuseTheRest(0x12)
        }
    }

    private fun eventually(what: String, test: () -> Boolean) {
        val deadline = System.nanoTime() + 60_000_000_000
        while (!test()) {
            if (System.nanoTime() > deadline) throw AssertionError("never happened: $what")
            Thread.sleep(1)
        }
    }

    private fun pass(ms: Long) {
        limit += ms
        eventually("time reaches $limit") { clock.ms >= limit }
        recorder.settle()
    }

    private fun until(what: String, test: () -> Boolean) {
        val end = limit + 60_000
        while (!test()) {
            if (limit >= end) throw AssertionError("not within 60 s: $what")
            pass(100)
        }
    }

    /** A scan pressed mid-drive: the drive's asking stops (`L`) before the scan opens the board (`O`), and its tally ends as before. */
    @Test fun aScanStartingMidDriveSendsLThenO() {
        val store = scans
        val w = store.create(ScanInfo("", store.carFor(verna.ids.toSet()), wall, ScanEngine.OFF, firstCheck = FirstCheck.Passed, status = ScanStatus.Done))
        w.answer(Answer(Request.of(0x7E0, 0x01, 0x05)!!, Outcome.ANSWERED, null, 3, byteArrayOf(0x41, 0x05, 0x7B), 10, 0x7E8))
        w.close()
        val b = SimBoard(
            broadcast, clock, version = "V1015", car = verna7E0.asBoardCar,
            wait = { if (clock.ms < limit && recorder.backlog < 10_000) clock.ms += it else Thread.sleep(1) },
        )
        try {
            recorder.attach { b }
            limit += 500
            eventually("listening") { recorder.state.value.link == Link.LISTENING }
            pass(11_000)
            recorder.record()
            eventually("recording") { recorder.state.value.recording }
            until("the drive asks") { b.written.any { it.startsWith("t") } }
            pass(2_000)
            recorder.startScan()
            until("the scan asks") { b.written.any { it.startsWith("t") && it != DRIVE_REQUEST } }
            val firstScan = b.written.indexOfFirst { it.startsWith("t") && it != DRIVE_REQUEST }
            val lastDrive = b.written.subList(0, firstScan).lastIndexOf(DRIVE_REQUEST)
            assertEquals(listOf("L", "O"), b.written.subList(lastDrive, firstScan).filter { it == "O" || it == "L" })
            recorder.pauseScan()
            until("paused") { !recorder.scan.value.running }
            // the scan is the first lane: it paused because it was asked to, never because the board was taken from it
            assertEquals(ScanStatus.Paused(PauseWhy.USER), recorder.scan.value.status)
            val asking = checkNotNull(drives.list().first().asking)
            assertTrue(asking.on)
            assertNull(asking.stoppedWhy)
            assertTrue("$asking", asking.sent > 5)
            assertEquals(0, asking.missed)
        } finally {
            limit += 1_000
            recorder.shutdown()
        }
    }

    private companion object {
        val DRIVE_REQUEST = Request.of(0x7E0, 0x01, 0x05)!!.slcan()
    }
}
