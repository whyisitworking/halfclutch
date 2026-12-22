package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import dev.cardiag.board.BoardPort
import dev.cardiag.board.FakeClock
import dev.cardiag.board.SimBoard
import dev.cardiag.board.SimCar
import dev.cardiag.board.TimedLine
import dev.cardiag.car.CarProfile
import dev.cardiag.check.CheckState
import dev.cardiag.check.CheckStore
import dev.cardiag.check.EngineCheck
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.lines
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStatus
import dev.cardiag.scan.ScanStore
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

/** The engine check end to end: the recorder, a pretend board at V1015 and a pretend car. */
class CheckRunTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val noHanging: Timeout = Timeout.seconds(180)
    private val verna = CarProfile.verna()
    private val clock = FakeClock(1_000_000)
    @Volatile private var limit = clock.ms
    private val wall = 1_797_616_209_055L
    private val drives get() = DriveStore(File(folder.root, "drives"), "0.1") { Long.MAX_VALUE }
    private val scans get() = ScanStore(File(folder.root, "scans"), clock)
    private val kept get() = CheckStore(File(folder.root, "engine-check.json"))
    private val recorder by lazy { Recorder(drives, verna, clock, { wall + clock.ms }, scans, kept) }

    @Volatile private var speed = 0
    @Volatile private var rpm = 0
    @Volatile private var noSpeed = false

    /** The car in the profile, or with [stranger] another car: each of its ids every 50 ms, going at [speed]. */
    private inner class Broadcast(private val stranger: Boolean) : AbstractList<TimedLine>() {
        override val size = verna.ids.size * 20
        override fun get(index: Int): TimedLine {
            val id = verna.ids[index % verna.ids.size].let { if (noSpeed && it == SPEED_ID) verna.ids.first() else it }
            val data = IntArray(8)
            if (id == SPEED_ID) { data[2] = (rpm * 4) and 0xFF; data[3] = (rpm * 4) shr 8; data[6] = speed }
            val shown = if (stranger && id == SPEED_ID) 0x17C else id
            return TimedLine(index / verna.ids.size * 50L, "t%03X8".format(shown) + data.joinToString("") { "%02X".format(it) })
        }
    }

    private val car = SimCar()
    private val engine = car.module(0x7E0).apply {
        answer("0101", 0x41, 0x01, 0x00, 0x07, 0x65, 0x00)
        answer("03", 0x43, 0x00)
        answer("07", 0x47, 0x00)
        answer("1800FF00", 0x58, 0x00)
        answer("0105", 0x41, 0x05, 0x7B)
        answer("0100", 0x41, 0x00, 0x08, 0x00, 0x00, 0x00)
        refuseTheRest(0x11)
    }

    /** The car moves off as the answer to this service comes. */
    @Volatile private var moveOn = 0
    private fun moveOff(reply: List<TimedLine>): List<TimedLine> {
        speed = 10
        return reply + TimedLine(reply.last().tMs, "t%03X80000000000000A00".format(SPEED_ID))
    }

    /** The board fails to send the next request of this service. */
    @Volatile private var faultOn = 0
    private lateinit var current: SimBoard

    private fun board(stranger: Boolean = false, version: String = "V1015", openAfterMs: Long = 3_000): SimBoard = SimBoard(
        Broadcast(stranger), clock, version = version, openAfterMs = openAfterMs,
        car = SimBoardCar@{ r ->
            askedAt += speed
            if (r.service == moveOn) return@SimBoardCar moveOff(car.asBoardCar(r))
            if (r.service == faultOn) { faultOn = 0; current.status = 0x80 }
            if (r.payload.joinToString("") { "%02X".format(it) } == lose) { lose = null; emptyList() } else car.asBoardCar(r)
        },
        wait = { if (clock.ms < limit && recorder.backlog < 10_000 && recorder.scanBacklog < 10_000) clock.ms += it else Thread.sleep(1) },
    ).also { current = it }
    /** The road speed at each request. */
    private val askedAt = java.util.concurrent.CopyOnWriteArrayList<Int>()
    /** The next reply to this request is lost. */
    @Volatile private var lose: String? = null

    private fun eventually(what: String, test: () -> Boolean) {
        val deadline = System.nanoTime() + 60_000_000_000
        while (!test()) {
            if (System.nanoTime() > deadline) throw AssertionError("never happened: $what; ${recorder.check.value}")
            Thread.sleep(1)
        }
    }

    private fun pass(ms: Long) {
        limit += ms
        eventually("time reaches $limit") { clock.ms >= limit }
        recorder.settle()
    }

    private fun steps(ms: Long) = repeat((ms / 100).toInt()) { pass(100) }

    private fun until(what: String, mostMs: Long = 60_000, test: () -> Boolean) {
        val end = limit + mostMs
        while (!test()) {
            if (limit >= end) throw AssertionError("not within $mostMs ms: $what; ${recorder.check.value}")
            pass(20)
        }
    }

    private fun attach(port: SimBoard, pretend: Boolean = false) {
        recorder.attach { if (pretend) object : BoardPort by port { override val pretend = true } else port }
        limit += 500
        eventually("listening") { recorder.state.value.link == Link.LISTENING }
    }

    private fun unplug(b: SimBoard) { b.unplug(); limit += 200; eventually("unplugged") { recorder.state.value.link == Link.NONE } }
    private fun requests(b: SimBoard) = b.written.filter { it.startsWith("t") }
    /** `O` and `L` after the session opened the board. */
    private fun opensAndCloses(b: SimBoard) = b.written.drop(4).filter { it == "O" || it == "L" }
    private fun done() = recorder.check.value as? CheckState.Done
    private fun record() { recorder.record(); eventually("recording") { recorder.state.value.recording } }

    /** The car scanned before, so that its drives ask for 01 05. */
    private fun scanned() {
        val store = scans
        val w = store.create(ScanInfo("", store.carFor(verna.ids.toSet()), wall, ScanEngine.OFF, firstCheck = FirstCheck.Passed, status = ScanStatus.Done))
        w.answer(Answer(Request.of(0x7E0, 0x01, 0x05)!!, Outcome.ANSWERED, null, 3, byteArrayOf(0x41, 0x05, 0x7B), 10, 0x7E8))
        w.close()
    }

    @After fun end() { limit += 1_000; recorder.shutdown() }

    @Test fun aParkedCarIsAskedOnceAndHasNoProblems() {
        val b = board()
        assertEquals(CheckState.Waiting, recorder.check.value)
        attach(b)
        until("done") { done() != null }
        assertEquals(CODES, requests(b))
        assertEquals(listOf("O", "L"), opensAndCloses(b))
        val check = done()!!.check
        assertEquals(emptyList<Any>(), check.problems)
        assertEquals(false, check.light)
        assertTrue(check.atMs in wall..wall + clock.ms)
        steps(20_000)
        assertEquals("once", CODES, requests(b))
        assertEquals(check, recorder.lastCheck.value)
        assertEquals(check, kept.read())
    }

    @Test fun codesInALongReplyAreNamed() {
        engine.answer("0101", 0x41, 0x01, 0x84, 0x07, 0x65, 0x00)
        engine.answer("03", 0x43, 0x04, 0x04, 0x01, 0x02, 0x99, 0x00, 0x87, 0x01, 0x01)
        engine.answer("1800FF00", 0x58, 0x02, 0x04, 0x01, 0x60, 0x11, 0x88, 0x60)
        attach(board())
        until("done") { done() != null }
        val check = done()!!.check
        assertEquals(listOf("P0401", "P0299", "P0087", "P0101", "P1188"), check.stored.map { it.code })
        assertEquals("Exhaust recirculation (EGR) is too low", check.problems.first().name)
        assertNull(check.problems.last().name)
        assertEquals(true, check.light)
    }

    @Test fun pleaseWaitIsWaitedFor() {
        engine.wait("03", 0x43, 0x01, 0x04, 0x01)
        attach(board())
        until("done") { done() != null }
        assertEquals(listOf("P0401"), done()!!.check.stored.map { it.code })
    }

    @Test fun anEngineThatDoesNotAnswerSaysNothing() {
        for (q in listOf("0101", "03", "07", "0A", "1800FF00")) engine.silent(q)
        val before = EngineCheck(3, emptyList())
        kept.write(before)
        val b = board()
        attach(b)
        until("asked") { recorder.check.value == CheckState.Checking }
        until("no answer") { recorder.check.value == CheckState.NoAnswer }
        steps(10_000)
        assertEquals("each list twice, then no more", listOf(0, 0, 1, 1, 2, 2, 3, 3, 4, 4).map { CODES[it] }, requests(b))
        assertEquals("the last finished one stays", before, recorder.lastCheck.value)
        assertEquals(before, kept.read())
    }

    @Test fun theLastCheckIsThereBeforeAnyAdapter() {
        val before = EngineCheck(3, emptyList(), light = false)
        kept.write(before)
        eventually("read") { recorder.lastCheck.value == before }
        assertEquals(CheckState.Waiting, recorder.check.value)
    }

    @Test fun aMovingCarIsNotAskedUntilItStands() {
        speed = 30
        val b = board()
        attach(b)
        steps(10_000)
        assertTrue(requests(b).isEmpty() && "O" !in b.written)
        speed = 0
        steps(2_000)
        assertTrue("a moment is not enough", requests(b).isEmpty())
        until("done") { done() != null }
        assertTrue(askedAt.all { it == 0 })
    }

    @Test fun aSpeedNoLongerHeardIsNotParked() {
        speed = 30
        val b = board()
        attach(b)
        steps(5_000)
        noSpeed = true
        speed = 0
        steps(15_000)
        assertEquals(CheckState.Waiting, recorder.check.value)
        assertTrue(requests(b).isEmpty())
        noSpeed = false
        until("done") { done() != null }
    }

    @Test fun movingOffMidCheckStopsItAndItStartsOverAtTheNextStandstill() {
        engine.silent("03") // waits 1.5 s
        val b = board()
        attach(b)
        until("03 asked") { requests(b).size == 2 }
        speed = 10
        pass(300)
        assertEquals(CheckState.Waiting, recorder.check.value)
        assertEquals("L", opensAndCloses(b).last())
        steps(5_000)
        assertEquals("nothing while it moves", CODES.take(2), requests(b))
        engine.answer("03", 0x43, 0x00)
        speed = 0
        until("done") { done() != null }
        assertEquals("from the start again", CODES.take(2) + CODES, requests(b))
        assertTrue(askedAt.all { it == 0 })
    }

    @Test fun movingOffAsTheLastAnswerComesIsStillDone() {
        moveOn = 0x18
        val b = board()
        attach(b)
        until("the last question") { requests(b).size == CODES.size }
        steps(500)
        assertEquals(10, speed)
        assertTrue("${recorder.check.value}", done()!!.check.complete)
    }

    /**
     * 03 is empty, then the go is interrupted ([between]) and the engine stores a code meanwhile: the empty answer is old,
     * and must not make "no problems" with the later ones.
     */
    private fun aCodeStoredBetweenTwoGoes(between: (SimBoard) -> Unit) {
        engine.silent("07")
        val b = board()
        attach(b)
        until("07 asked, 03 empty") { requests(b).lastOrNull() == CODES[2] }
        engine.answer("0101", 0x41, 0x01, 0x81, 0x0F, 0x80, 0x00)
        engine.answer("03", 0x43, 0x01, 0x04, 0x01)
        engine.answer("07", 0x47, 0x00)
        between(b)
        until("done") { done() != null }
        assertEquals("all of them again", CODES, requests(b).takeLast(CODES.size))
        assertEquals(listOf("P0401"), done()!!.check.stored.map { it.code })
        assertTrue(done()!!.check.complete)
    }

    @Test fun aCodeStoredOnADriveBetweenTwoGoesIsFound() = aCodeStoredBetweenTwoGoes {
        speed = 40
        steps(300_000)
        speed = 0
    }

    @Test fun aCodeStoredAroundAScanBetweenTwoGoesIsFound() = aCodeStoredBetweenTwoGoes {
        recorder.startScan()
        steps(20_000)
        assertTrue("the scan runs", recorder.scan.value.running)
        recorder.pauseScan()
        until("paused") { !recorder.scan.value.running }
    }

    @Test fun aCodeStoredAsTheEngineStartsBetweenTwoGoesIsFound() = aCodeStoredBetweenTwoGoes { b ->
        b.silence(true) // cranking: the car goes quiet
        steps(1_500)
        rpm = 850
        b.silence(false)
    }

    /** Only the last go counts: what an earlier one found may be gone. */
    @Test fun aProblemOnlyAnEarlierGoFoundIsNotTold() {
        engine.answer("03", 0x43, 0x01, 0x04, 0x01)
        engine.silent("07")
        val b = board()
        attach(b)
        threeInterruptedGoes(b, CODES[2]) { engine.answer("03", 0x43, 0x00) }
        assertEquals(CheckState.NoAnswer, recorder.check.value)
    }

    /** Stop-and-go traffic: at most three goes, however many red lights. */
    private fun threeInterruptedGoes(b: SimBoard, at: String, whileMoving: () -> Unit = {}) {
        repeat(3) { go ->
            until("go ${go + 1}") { requests(b).count { it == at } == go + 1 }
            assertEquals(CheckState.Checking, recorder.check.value)
            speed = 10
            pass(300)
            whileMoving()
            if (go < 2) assertEquals(CheckState.Waiting, recorder.check.value)
            steps(2_000)
            speed = 0
        }
    }

    @Test fun afterThreeInterruptedGoesWhatWasFoundIsTold() {
        engine.answer("03", 0x43, 0x01, 0x04, 0x01)
        engine.silent("07")
        val b = board()
        attach(b)
        threeInterruptedGoes(b, CODES[2])
        val check = done()!!.check
        assertEquals(listOf("P0401"), check.problems.map { it.code })
        assertFalse(check.complete)
        val sent = requests(b).size
        steps(20_000)
        assertEquals("not again", sent, requests(b).size)
    }

    @Test fun afterThreeInterruptedGoesWithNothingFoundThereIsNoAnswer() {
        engine.silent("07")
        val b = board()
        attach(b)
        threeInterruptedGoes(b, CODES[2])
        assertEquals(CheckState.NoAnswer, recorder.check.value)
    }

    @Test fun itIsAskedOnlyOnceTheCarsIdsAreSettled() {
        val b = board()
        attach(b)
        steps(8_500)
        assertNull(recorder.broadcastIds())
        assertTrue(requests(b).isEmpty() && "O" !in b.written)
        until("done") { done() != null }
    }

    /** The phone powers the board, so the car's end of the cable can move to another car with no unplug seen. */
    @Test fun aCarSilentForOverAMinuteIsANewOne() {
        val b = board()
        attach(b)
        until("done") { done() != null }
        val check = done()
        b.silence(true)
        steps(3_000)
        assertEquals("nothing is said of a car not heard", CheckState.Waiting, recorder.check.value)
        b.silence(false)
        until("shown again") { recorder.check.value == check }
        steps(12_000)
        assertEquals("a short silence is the same car", CODES, requests(b))
        b.silence(true)
        steps(61_000)
        b.silence(false)
        steps(2_000)
        assertEquals("not the old result", CheckState.Waiting, recorder.check.value)
        until("asked again") { done() != null }
        assertEquals(CODES + CODES, requests(b))
    }

    @Test fun aReplugWithinAMinuteIsNotAskedAgainALaterOneIs() {
        val first = board()
        attach(first)
        until("done") { done() != null }
        val check = done()
        unplug(first)
        assertEquals(CheckState.Waiting, recorder.check.value)
        limit += 30_000; clock.ms = limit
        val second = board()
        attach(second)
        until("shown again") { recorder.check.value == check }
        steps(10_000)
        assertTrue(requests(second).isEmpty())
        unplug(second)
        limit += 61_000; clock.ms = limit
        val third = board()
        attach(third)
        until("asked again") { done().let { it != null && it != check } }
        assertEquals(CODES, requests(third))
    }

    @Test fun aReplugIntoACarTheAppDoesNotKnowShowsNothing() {
        val first = board()
        attach(first)
        until("done") { done() != null }
        unplug(first)
        val second = board(stranger = true)
        attach(second)
        steps(10_000)
        assertEquals(CheckState.Waiting, recorder.check.value)
        assertTrue(requests(second).isEmpty())
    }

    @Test fun oneLostReplyIsAskedForAgain() {
        lose = "03"
        val b = board()
        attach(b)
        until("done") { done() != null }
        assertEquals(listOf(CODES[0], CODES[1]) + CODES.drop(1), requests(b))
    }

    /** The stage's car: its result is shown, never kept, and never taken for the next car's. */
    @Test fun aPretendCarsCheckIsNotKept() {
        val real = EngineCheck(3, emptyList())
        kept.write(real)
        val stage = board()
        attach(stage, pretend = true)
        until("done") { done() != null }
        recorder.settle()
        assertEquals(real, kept.read())
        assertEquals(real, recorder.lastCheck.value)
        unplug(stage)
        assertEquals(real, recorder.lastCheck.value)
        val b = board()
        attach(b)
        until("asked") { done() != null }
        assertEquals(CODES, requests(b))
        assertEquals(done()!!.check, kept.read())
    }

    @Test fun anOlderBoardIsNeverAsked() {
        val b = board(version = "V1014")
        attach(b)
        steps(10_000)
        assertTrue(requests(b).isEmpty() && "O" !in b.written)
        assertEquals(CheckState.Waiting, recorder.check.value)
    }

    @Test fun aBoardNotReadyIsTriedAgainLater() {
        val b = board(openAfterMs = Long.MAX_VALUE / 4)
        attach(b)
        steps(23_000)
        assertEquals("L", opensAndCloses(b).last())
        assertEquals(CheckState.Waiting, recorder.check.value)
        val opens = b.written.count { it == "O" }
        steps(30_000)
        assertEquals(opens, b.written.count { it == "O" })
        steps(35_000)
        assertTrue(b.written.count { it == "O" } > opens)
        assertTrue(requests(b).isEmpty())
    }

    @Test fun twoBoardFaultsEndIt() {
        engine.silent("03")
        val b = board()
        attach(b)
        until("asking") { requests(b).isNotEmpty() }
        b.status = 0x80
        until("stopped") { recorder.check.value == CheckState.Waiting }
        val sent = requests(b).size
        steps(50_000)
        assertEquals("rests a minute", sent, requests(b).size)
        until("again") { requests(b).size > sent }
        b.status = 0x80
        until("given up") { recorder.check.value == CheckState.NoAnswer }
        val all = requests(b).size
        steps(70_000)
        assertEquals(all, requests(b).size)
    }

    /** Nothing is asked of it before its driver has answered the two questions (D46, D49), standing or not. */
    @Test fun aCarTheAppDoesNotKnowIsNeverAsked() {
        val b = board(stranger = true)
        attach(b)
        steps(30_000)
        assertTrue(requests(b).isEmpty() && "O" !in b.written)
        assertEquals(CheckState.Waiting, recorder.check.value)
        assertNull(recorder.lastCheck.value)
    }

    // ---- beside a scan and a drive

    @Test fun aScanTakesTheBoardAndTheCheckStartsOverAfterIt() {
        engine.silent("03")
        engine.answer("0100", 0x41, 0x00, 0x80, 0x00, 0x00, 0x00)
        // the scan needs the car's ids settled, 10 s after the first message: until then the car moves
        speed = 5
        val b = board()
        attach(b)
        steps(11_000)
        speed = 0
        until("03 asked") { requests(b).size == 2 }
        recorder.startScan()
        until("the scan asks") { requests(b).size > 2 }
        assertEquals(CheckState.Waiting, recorder.check.value)
        val scanFrom = b.written.indexOfLast { it == "O" }
        assertEquals(listOf("L", "O"), b.written.subList(b.written.indexOf(CODES[1]), scanFrom + 1).filter { it == "O" || it == "L" })
        steps(5_000)
        assertTrue("the scan still runs", recorder.scan.value.running)
        assertEquals(CheckState.Waiting, recorder.check.value)
        engine.answer("03", 0x43, 0x00)
        recorder.pauseScan()
        until("paused") { !recorder.scan.value.running }
        val scanned = requests(b).size
        until("done") { done() != null }
        assertEquals("from the start again", CODES, requests(b).drop(scanned))
    }

    @Test fun aDriveGoesOnAskingAfterTheCheckAndKeepsWhatWasAsked() {
        scanned()
        speed = 20
        val b = board()
        attach(b)
        steps(11_000)
        record()
        until("the drive asks") { requests(b).size > 10 }
        assertTrue("never while moving", requests(b).all { it == DRIVE })
        speed = 0
        until("done") { done() != null }
        val at = CODES.map { requests(b).indexOf(it) }
        assertEquals("in one go", (at.first()..at.last()).toList(), at)
        val until = requests(b).size
        steps(3_000)
        assertTrue("the drive goes on", requests(b).drop(until).size > 10 && requests(b).drop(until).all { it == DRIVE })
        // O for the drive, L O for the check, L O for the drive again
        assertEquals(listOf("O", "L", "O", "L", "O"), opensAndCloses(b))
        recorder.stop()
        eventually("stopped") { !recorder.state.value.recording }
        steps(300)
        val drive = drives.list().first()
        val raw = drives.lines(drive.id).map { it.second }
        assertTrue("asked, in the raw log", raw.containsAll(CODES))
        assertTrue("answered, in the raw log", raw.any { it.startsWith("t7E8802430") } && raw.any { it.startsWith("t7E88025800") })
        val asking = checkNotNull(drive.asking)
        assertTrue(asking.on)
        assertNull(asking.stoppedWhy)
        assertEquals(0, asking.missed)
        // the check's questions are not the drive's
        assertEquals(requests(b).count { it == DRIVE }, asking.sent)
    }

    @Test fun aFaultOfTheChecksIsNotTheDrives() {
        scanned()
        speed = 20
        val b = board()
        attach(b)
        steps(11_000)
        record()
        until("the drive asks") { requests(b).size > 10 }
        faultOn = 0x18
        speed = 0
        until("done") { done() != null }
        val sent = requests(b).size
        steps(5_000)
        assertTrue("the drive goes on", requests(b).size > sent + 20)
        recorder.stop()
        eventually("stopped") { !recorder.state.value.recording }
        steps(300)
        val asking = checkNotNull(drives.list().first().asking)
        assertTrue(asking.on)
        assertNull(asking.stoppedWhy)
    }

    /** A check in the middle is not the end of a drive: the count of drives ended by faults is left alone until the drive ends. */
    @Test fun aCheckDoesNotBreakARunOfFaultedDrives() {
        scanned()
        val key = scans.carFor(verna.ids.toSet())
        speed = 20
        val b = board()
        attach(b)
        steps(11_000)
        scans.driveAsked(key, offByFault = true)
        record()
        until("the drive asks") { requests(b).isNotEmpty() }
        speed = 0
        until("done") { done() != null }
        until("the drive asks again") { requests(b).last() == DRIVE }
        b.status = 0x80
        steps(5_000)
        recorder.stop()
        eventually("stopped") { !recorder.state.value.recording }
        steps(300)
        assertTrue(scans.askingOff(key))
    }

    @Test fun nothingOutsideTheAllowedServicesIsSentAndOnlyToTheEngine() {
        val b = board()
        attach(b)
        until("done") { done() != null }
        val allowed = setOf(0x01, 0x03, 0x07, 0x0A, 0x18)
        for (r in requests(b)) {
            assertTrue(r, r.startsWith("t7E08") && r.substring(7, 9).toInt(16) in allowed)
        }
        assertFalse(b.written.any { it.isNotEmpty() && it[0] !in "CNVLFOt" })
    }

    private companion object {
        const val SPEED_ID = 0x316
        const val DRIVE = "t7E080201050000000000"
        val CODES = listOf("t7E080201010000000000", "t7E080103000000000000", "t7E080107000000000000", "t7E08010A000000000000", "t7E08041800FF00000000")
    }
}
