package dev.cardiag.recording

import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import dev.cardiag.asking.ScanPlan
import dev.cardiag.board.FakeClock
import dev.cardiag.board.SimBoard
import dev.cardiag.board.SimCar
import dev.cardiag.board.TimedLine
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.scan.CheckFail
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.PauseWhy
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanStatus
import dev.cardiag.scan.ScanStore
import kotlinx.coroutines.flow.update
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

/** A scan run end to end: the recorder, a pretend board at V1015 and a pretend car. */
class ScanRunTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val noHanging: Timeout = Timeout.seconds(180)
    private val verna = CarProfile.verna()
    private val clock = FakeClock(1_000_000)
    @Volatile private var limit = clock.ms
    private val wall = 1_797_616_209_055L
    private val drives get() = DriveStore(File(folder.root, "drives"), "0.1") { Long.MAX_VALUE }
    private val scans get() = ScanStore(File(folder.root, "scans"), clock)
    @Volatile private var current: Recorder? = null
    private val recorder: Recorder get() = current ?: newRecorder().also { current = it }
    private fun newRecorder() = Recorder(drives, verna, clock, { wall + clock.ms }, scans)

    /** The car in the profile: each of its ids every 50 ms, with its engine speed and road speed as set. */
    private class Broadcast(private val ids: List<Int>, private val extra: Int? = null) : AbstractList<TimedLine>() {
        @Volatile var speed = 0
        @Volatile var rpm = 0
        /** The message with the speed stops coming; another of the car's own takes its place. */
        @Volatile var noSpeed = false
        /** The extra id stops coming, the same way. */
        @Volatile var noExtra = false
        private val all = ids + listOfNotNull(extra)
        override val size = all.size * 20
        override fun get(index: Int): TimedLine {
            val id = all[index % all.size].let { if ((noSpeed && it == ENGINE_SPEED_ID) || (noExtra && it == extra)) all.first() else it }
            val data = IntArray(8)
            if (id == ENGINE_SPEED_ID) { data[2] = (rpm * 4) and 0xFF; data[3] = (rpm * 4) shr 8; data[6] = speed }
            return TimedLine(index / all.size * 50L, "t%03X8".format(id) + data.joinToString("") { "%02X".format(it) })
        }
    }

    private val broadcast = Broadcast(verna.ids)
    private val car = SimCar()
    private val engine = car.module(0x7E0).apply {
        answer("0100", 0x41, 0x00, 0x80, 0x00, 0x00, 0x00) // only PID 01
        answer("0101", 0x41, 0x01, 0x00, 0x07, 0x65, 0x00)
        answer("2101", 0x61, 0x01, *IntArray(20) { it }) // a long reply
        answer("1A90", 0x5A, 0x90, *IntArray(17) { 0x41 + it })
        for (probe in listOf("22F190", "22F187", "22F189", "22F18C")) refuse(probe, 0x11)
        refuseTheRest(0x12)
    }

    private fun board(version: String = "V1015", lines: List<TimedLine> = broadcast, openAfterMs: Long = 3_000) = SimBoard(
        lines, clock, version = version, car = car.asBoardCar, openAfterMs = openAfterMs,
        wait = { if (clock.ms < limit && recorder.backlog < 10_000 && recorder.scanBacklog < 10_000) clock.ms += it else Thread.sleep(1) },
    )

    private fun eventually(what: String, test: () -> Boolean) {
        val deadline = System.nanoTime() + 60_000_000_000
        while (!test()) {
            if (System.nanoTime() > deadline) throw AssertionError("never happened: $what; ${recorder.scan.value}")
            Thread.sleep(1)
        }
    }

    private fun pass(ms: Long) {
        limit += ms
        eventually("time reaches $limit") { clock.ms >= limit }
        recorder.settle()
    }

    /** Passes time until [test] is true, a little at a time. */
    private fun until(what: String, mostMs: Long = 300_000, test: () -> Boolean) {
        val end = limit + mostMs
        while (!test()) {
            if (limit >= end) throw AssertionError("not within $mostMs ms: $what; ${recorder.scan.value}")
            pass(100)
        }
    }

    /** Plugs [port] in and listens long enough to know the car. */
    private fun attach(port: SimBoard) {
        recorder.attach { port }
        limit += 500
        eventually("listening") { recorder.state.value.link == Link.LISTENING }
        pass(11_000)
    }

    private fun requests(b: SimBoard) = b.written.filter { it.startsWith("t") }

    /** "L" came after the last request. */
    private fun listeningAgain(b: SimBoard) = b.written.lastIndexOf("L") > b.written.indexOfLast { it.startsWith("t") }

    private fun theScan() = scans.list().single()

    /** Lets the reader see that it was let go, as the real board's reads time out by themselves. */
    private fun close() { limit += 1_000; recorder.shutdown() }

    @After fun end() = close()

    @Test fun aWholeScanOfOneModule() {
        val b = board()
        attach(b)
        val ready = recorder.scan.value
        assertTrue("$ready", ready.canStart)
        assertEquals(ScanEngine.OFF, ready.engine)
        // asking during drives was turned off by faults; a scan whose first check passes turns it on again
        val key = scans.carFor(verna.ids.toSet())
        scans.setAskingOff(key, true)
        recorder.startScan()
        assertTrue(recorder.scan.value.running)
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        assertFalse(scans.askingOff(key))
        val s = recorder.scan.value
        assertFalse(s.running)
        val info = theScan()
        assertEquals(ScanStatus.Done, info.status)
        assertEquals(FirstCheck.Passed, info.firstCheck)
        assertEquals(listOf("7E0"), info.modules)
        assertEquals(ScanEngine.OFF, info.engine)
        val rows = scans.answers(info.id)
        assertEquals(s.asked, rows.size)
        assertEquals(info.asked, rows.size)
        assertTrue("${rows.size}", rows.size > 1_000)
        assertEquals("the first check, then 01 00 to the engine once more", rows.size, rows.map { it.request.slcan() }.distinct().size + 1)
        assertEquals(1, s.modules)
        assertEquals(rows.count { it.outcome == Outcome.ANSWERED }, s.answers)
        // every request the board was given has its row; the rest were never sent because the car uses their ids
        val sent = requests(b)
        assertTrue(sent.toSet().all { line -> rows.any { it.request.slcan() == line } })
        assertTrue(rows.filter { it.request.slcan() !in sent }.all { it.outcome == Outcome.NOT_SENT })
        assertTrue(rows.filter { it.request.slcan() in sent }.none { it.outcome == Outcome.NOT_SENT })
        assertEquals("t7E080201000000000000", sent.first())
        assertTrue(listeningAgain(b))
        assertEquals(info.id, s.id)
        assertEquals(4, s.progress?.step)
        assertEquals(listOf(0x7E0), s.progress?.modules?.map { it.id })
        assertTrue(s.progress!!.modules.single().done)
        assertTrue("no Mode 22 module, no long sweep", s.progress!!.mode22.isEmpty())
        // the raw log holds the car's own messages and the asking alike
        val raw = java.io.ByteArrayOutputStream().also { scans.export(info.id, it) }.toByteArray()
        val log = java.util.zip.ZipInputStream(raw.inputStream()).use { z ->
            generateSequence { z.nextEntry }.first { it.name == "raw.log" }; z.readBytes().toString(Charsets.US_ASCII)
        }
        assertTrue(log.contains(" t3168") && log.contains(" t7E08") && log.contains(" t7E88"))
    }

    /** D52: a module's trouble codes and on-board tests, through the board, follow-ups and all. */
    @Test fun aScanAsksForTroubleCodesAndOnBoardTests() {
        engine.onBoardTests()
        engine.troubleCodes(0x123456, 0xABCDEF)
        engine.answer("0A", 0x4A, 0x00)
        engine.answer("1802FF00", 0x58, 0x01, 0x12, 0x34, 0xE0)
        engine.answer("1904123456FF", 0x59, 0x04, 0x12, 0x34, 0x56, 0x08, 0x01, 0x02, 0x41, 0x42, 0x43)
        val b = board()
        attach(b)
        recorder.startScan()
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        val rows = scans.answers(theScan().id).filter { it.request.to == 0x7E0 }
        fun hex(r: Request) = r.payload.joinToString("") { "%02X".format(it) }
        fun row(payload: String) = rows.single { hex(it.request) == payload }
        for (p in listOf("0600", "0601", "0602", "0A", "1802FF00", "1902FF", "1904123456FF")) assertEquals(p, Outcome.ANSWERED, row(p).outcome)
        assertEquals(Outcome.REFUSED, row("1800FF00").outcome)
        val tail = rows.map { hex(it.request) }.dropWhile { it != "0600" }.takeWhile { it != "22F190" }
        assertEquals(listOf("0600", "0601", "0602", "0A", "1800FF00", "1802FF00", "1901FF", "1902FF", "190A", "1903",
            "1904123456FF", "1906123456FF", "1904ABCDEFFF", "1906ABCDEFFF"), tail)
        assertTrue("t7E08061904ABCDEFFF00" in requests(b))
        assertEquals(0, recorder.snapshot().errors)
    }

    /**
     * The board answers a long reply's first frame with flow control, and echoes it like every frame it sends. That echo
     * is not the car using the module's id: the module is still asked everything after its first long reply.
     */
    @Test fun longRepliesDoNotEndTheAskingOfTheirModule() {
        engine.answer("2102", 0x61, 0x02, *IntArray(30) { it })
        val b = board()
        attach(b)
        recorder.startScan()
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        val rows = scans.answers(theScan().id)
        fun row(payload: String) = rows.single { r -> r.request.to == 0x7E0 && r.request.payload.joinToString("") { "%02X".format(it) } == payload }
        for (p in listOf("1A90", "2101", "2102")) assertEquals(p, Outcome.ANSWERED, row(p).outcome)
        assertEquals(Outcome.ANSWERED, row("0101").outcome)
        assertTrue("${recorder.scan.value.answers}", recorder.scan.value.answers >= 5)
        // the sweep reaches every block of ids, and the board refuses none of it (Ruling Y)
        assertTrue(rows.none { it.code == dev.cardiag.asking.Answer.REFUSED_BY_BOARD })
        for (id in 0x708..0x70F) assertTrue("%03X".format(id), "t%03X80201000000000000".format(id) in requests(b))
        assertEquals(0, recorder.snapshot().errors)
    }

    /** The board heard an id before this app did (it was plugged in earlier): it refuses it, and that is no error. */
    @Test fun aRequestTheBoardRefusesIsKeptAsNotSentAndIsNotAnError() {
        val lines = Broadcast(verna.ids, extra = 0x7A0)
        val b = board(lines = lines)
        val keep = object : dev.cardiag.board.BoardPort by b { override fun close() = Unit }
        recorder.attach { keep }
        limit += 500
        eventually("listening") { recorder.state.value.link == Link.LISTENING }
        pass(2_000) // the board hears 0x7A0
        recorder.detach()
        lines.noExtra = true
        limit += 1_000
        recorder.attach { keep }
        limit += 500
        eventually("listening again") { recorder.state.value.link == Link.LISTENING }
        pass(11_000)
        recorder.startScan()
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        val rows = scans.answers(theScan().id)
        val refused = rows.filter { it.request.to == 0x7A0 }
        assertTrue(refused.isNotEmpty())
        for (r in refused) { assertEquals(Outcome.NOT_SENT, r.outcome); assertEquals(dev.cardiag.asking.Answer.REFUSED_BY_BOARD, r.code) }
        assertTrue(rows.filter { it.request.to != 0x7A0 }.none { it.code == dev.cardiag.asking.Answer.REFUSED_BY_BOARD })
        assertEquals(0, recorder.snapshot().errors)
    }

    /** D54's steps: the first check, then finding modules, then each module read, with counts the screens show. */
    @Test fun theStepsFollowTheScan() {
        attach(board())
        recorder.startScan()
        until("first check asked") { recorder.scan.value.progress != null }
        until("finding modules") { recorder.scan.value.progress?.step == 2 && recorder.scan.value.progress!!.sweepAsked > 10 }
        val sweep = recorder.scan.value
        assertEquals(listOf(0x7E0), sweep.progress!!.modules.map { it.id })
        assertTrue("$sweep", sweep.progress!!.sweepTotal > 400 && sweep.progress!!.sweepAsked < sweep.progress!!.sweepTotal)
        assertEquals("the scan's files are open, so it cannot be shared yet", theScan().id, sweep.open)
        assertEquals(theScan().id, sweep.id)
        assertTrue("time left is known", (sweep.secondsLeft ?: -1) > 0)
        until("reading the engine") { recorder.scan.value.progress?.let { it.step == 3 && it.modules.single().asked > 0 } == true }
        val reading = recorder.scan.value.progress!!
        assertTrue(reading.modules.single().asked in 1 until reading.modules.single().total)
        assertTrue("the service being asked is shown", reading.modules.single().asking != null)
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        assertEquals(4, recorder.scan.value.progress?.step)
        assertNull(recorder.scan.value.open)
    }

    /** D54: every New scan session is a scan of its own; a stopped one goes on only when chosen. */
    @Test fun aNewSessionNeverContinuesTheLastScan() {
        attach(board())
        recorder.startScan()
        pass(10_000)
        recorder.pauseScan()
        until("paused") { !recorder.scan.value.running }
        val first = theScan().id
        recorder.startScan()
        until("a second scan") { scans.list().size == 2 }
        assertTrue(recorder.scan.value.running)
        assertEquals(first, scans.list().last().id)
        assertEquals(ScanStatus.Paused(PauseWhy.USER), scans.list().last().status)
    }

    /** Continue pressed while the paused scan is being shared: nothing is asked, and the scan says why it waits. */
    @Test fun aScanBeingSharedIsNotContinued() {
        val b = board()
        attach(b)
        recorder.startScan()
        pass(20_000)
        recorder.pauseScan()
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.USER) }
        val writing = java.util.concurrent.CountDownLatch(1)
        val goOn = java.util.concurrent.CountDownLatch(1)
        val slow = object : java.io.OutputStream() {
            override fun write(b: Int) { if (writing.count > 0) { writing.countDown(); goOn.await() } }
        }
        val export = Thread { scans.export(theScan().id, slow) }.apply { start() }
        writing.await()
        val asked = requests(b).size
        val id = theScan().id
        recorder.startScan(scan = id)
        until("refused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.SHARING) }
        assertFalse(recorder.scan.value.running)
        pass(2_000)
        assertEquals("nothing is asked", asked, requests(b).size)
        goOn.countDown(); export.join()
        assertEquals(ScanStatus.Paused(PauseWhy.USER), theScan().status)
        recorder.startScan(scan = id)
        until("going on") { recorder.scan.value.running && requests(b).size > asked }
    }

    @Test fun movingPausesAndListensOnly() {
        val b = board()
        attach(b)
        recorder.startScan()
        pass(20_000)
        broadcast.speed = 12
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.MOVING) }
        assertFalse(recorder.scan.value.running)
        assertTrue(listeningAgain(b))
        val asked = requests(b).size
        pass(5_000)
        assertEquals("nothing more is asked", asked, requests(b).size)
        assertEquals(ScanStatus.Paused(PauseWhy.MOVING), theScan().status)
        assertFalse(recorder.scan.value.canStart)
    }

    @Test fun continueResumesWithoutARepeatedRequest() {
        val b = board()
        attach(b)
        recorder.startScan()
        pass(40_000)
        recorder.pauseScan()
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.USER) }
        assertTrue(listeningAgain(b))
        pass(3_000)
        assertTrue(recorder.scan.value.canStart)
        recorder.startScan(scan = theScan().id)
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        val sent = requests(b)
        assertEquals("the first check, then 01 00 to the engine once more", sent.size, sent.distinct().size + 1)
        val rows = scans.answers(theScan().id)
        assertEquals(rows.size, rows.map { it.request.slcan() }.distinct().size + 1)
        assertEquals(recorder.scan.value.asked, rows.size)
        assertEquals(1, scans.list().size)
    }

    @Test fun aPausedScanContinuesAfterTheAppWasClosed() {
        attach(board())
        recorder.startScan()
        pass(30_000)
        val before = recorder.scan.value.asked
        close()
        current = newRecorder()
        limit = clock.ms
        val b = board()
        attach(b)
        assertTrue(recorder.scan.value.canStart)
        recorder.startScan(scan = theScan().id)
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        assertTrue(recorder.scan.value.asked > before)
        val rows = scans.answers(theScan().id)
        assertEquals(rows.size, rows.map { it.request.slcan() }.distinct().size + 1)
        assertTrue("no new first check; 01 00 once, as the module's first question", requests(b).count { it == "t7E080201000000000000" } <= 1)
        assertTrue("the engine's reply id is not asked, though this board has not heard it yet", requests(b).none { it.startsWith("t7E8") })
        assertEquals(FirstCheck.Passed, theScan().firstCheck)
    }

    /** The phone's clock was set back while a scan was paused: the times it keeps go on from where they were, never back. */
    @Test fun aContinueAfterTheWallClockMovedBackKeepsTimeGoingForward() {
        var wallBack = 0L
        current = Recorder(drives, verna, clock, { wall + clock.ms - wallBack }, scans)
        val b = board()
        attach(b)
        recorder.startScan()
        pass(20_000)
        recorder.pauseScan()
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.USER) }
        wallBack = 3_600_000 // an hour back
        pass(1_000)
        recorder.startScan(scan = theScan().id)
        until("going on") { recorder.scan.value.running && scans.answers(theScan().id).size > recorder.scan.value.asked - 5 }
        pass(5_000)
        recorder.pauseScan()
        until("paused again") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.USER) }
        val out = java.io.ByteArrayOutputStream()
        dev.cardiag.scan.ScanFolder(File(folder.root, "scans/${theScan().id}")).copyRaw(out)
        val times = out.toString(Charsets.US_ASCII).lines().filter { it.isNotEmpty() && it[0] != '#' }.map { it.substringBefore(' ').toLong() }
        assertTrue(times.size > 100)
        assertTrue(times.all { it >= 0 })
        assertTrue("never back", times.zipWithNext().all { (x, y) -> y >= x })
        val answers = scans.answers(theScan().id).map { it.atMs }
        assertTrue("never back", answers.all { it >= 0 } && answers.zipWithNext().all { (x, y) -> y >= x })
    }

    @Test fun aBoardFaultPauses() {
        val b = board()
        attach(b)
        recorder.startScan()
        pass(10_000)
        b.status = 0x80
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.BOARD_FAULT) }
        assertTrue(listeningAgain(b))
        assertEquals(ScanStatus.Paused(PauseWhy.BOARD_FAULT), theScan().status)
    }

    /** D54: each way the link can drop pauses the scan, saying which, on storage too. */
    @Test fun pulledOutIsAPauseOnStorage() = linkDrop(PauseWhy.PULLED_OUT) { it.unplug() }

    @Test fun aFailedReadIsAPauseOnStorage() = linkDrop(PauseWhy.READ_FAILED) { it.failReads() }

    @Test fun aFailedSendIsAPauseOnStorage() = linkDrop(PauseWhy.SEND_FAILED) { it.failWrites() }

    @Test fun aBoardThatStopsAnsweringIsAPauseOnStorage() = linkDrop(PauseWhy.NOT_ANSWERING) { it.hang() }

    private fun linkDrop(why: PauseWhy, drop: (SimBoard) -> Unit) {
        val b = board()
        attach(b)
        recorder.startScan()
        pass(10_000)
        drop(b)
        // a board that is gone moves the pretend clock no more: wait in real time
        limit += 10_000
        eventually("paused") { recorder.scan.value.status == ScanStatus.Paused(why) }
        recorder.settle()
        assertEquals(ScanStatus.Paused(why), theScan().status)
        assertFalse(recorder.scan.value.canStart)
    }

    @Test fun silentBusPauses() {
        val b = board()
        attach(b)
        recorder.startScan()
        pass(10_000)
        b.silence(true)
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.SILENT) }
        assertTrue(listeningAgain(b))
    }

    @Test fun anOldBoardCannotAsk() = anOldBoardCannotAsk("V1011")

    @Test fun aV1013BoardCannotAsk() = anOldBoardCannotAsk("V1013")

    @Test fun aV1014BoardCannotAsk() = anOldBoardCannotAsk("V1014")

    /**
     * A board that refuses `O` when the scan starts (V1015 does until it has heard the car steadily for 3 s, as just
     * after it is plugged in): the scan waits, asks again, and runs once it is taken; nothing is sent meanwhile, and no
     * question is lost to the refusal.
     */
    @Test fun aScanWaitsForTheBoardToTakeOpen() {
        val b = board(openAfterMs = 20_000) // longer than attach() listens
        attach(b)
        recorder.startScan()
        pass(3_000)
        assertTrue(recorder.scan.value.running)
        assertTrue(requests(b).isEmpty())
        assertTrue(b.written.count { it == "O" } >= 2)
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        assertEquals(FirstCheck.Passed, theScan().firstCheck)
        val rows = scans.answers(theScan().id)
        assertTrue(rows.none { it.code == dev.cardiag.asking.Answer.REFUSED_BY_BOARD })
        assertEquals(0, recorder.snapshot().errors)
    }

    /** A board that never takes `O` (it has not heard the car steadily): after about 10 s the scan pauses, saying so. */
    @Test fun aBoardThatNeverTakesOpenPausesTheScan() {
        val b = board(openAfterMs = Long.MAX_VALUE / 4)
        attach(b)
        recorder.startScan()
        until("paused", mostMs = 20_000) { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.BOARD_NOT_READY) }
        assertFalse(recorder.scan.value.running)
        assertTrue(requests(b).isEmpty())
        assertEquals("L", b.written.last { it == "L" || it == "O" })
        assertEquals(ScanStatus.Paused(PauseWhy.BOARD_NOT_READY), theScan().status)
    }

    /** V1013 listens and guards, but lets none of D52's services through; V1014 can garble flow control. Only V1015 or newer asks. */
    private fun anOldBoardCannotAsk(version: String) {
        val b = board(version = version)
        attach(b)
        val s = recorder.scan.value
        assertFalse(s.canStart)
        assertEquals(ScanRefusal.BOARD_TOO_OLD, s.why)
        recorder.startScan(); pass(2_000)
        assertFalse(recorder.scan.value.running)
        assertTrue(requests(b).isEmpty())
        assertTrue("O" !in b.written)
    }

    @Test fun notBeforeTheCarIsKnown() {
        recorder.attach { board() }
        limit += 500
        eventually("listening") { recorder.state.value.link == Link.LISTENING }
        pass(2_000)
        assertFalse(recorder.scan.value.canStart)
        assertEquals(ScanRefusal.LISTENING, recorder.scan.value.why)
    }

    @Test fun aMovingCarCannotStart() {
        val b = board()
        broadcast.speed = 30
        attach(b)
        assertFalse(recorder.scan.value.canStart)
        recorder.startScan(); pass(1_000)
        assertFalse(recorder.scan.value.running)
        assertTrue(requests(b).isEmpty())
    }

    @Test fun aFirstCheckWithNoReplyStopsTheScan() {
        engine.silent("0100")
        val b = board()
        attach(b)
        recorder.startScan()
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        pass(5_000)
        assertEquals(listOf("t7E080201000000000000"), requests(b))
        assertEquals(FirstCheck.Failed(CheckFail.NO_REPLY), theScan().firstCheck)
        assertEquals(FirstCheck.Failed(CheckFail.NO_REPLY), recorder.scan.value.firstCheck)
        assertTrue(listeningAgain(b))
    }

    @Test fun aFirstCheckThatDisturbsTheBusStopsTheScan() {
        val b = board()
        attach(b)
        recorder.startScan()
        while (requests(b).isEmpty()) pass(1)
        pass(6) // the reply comes
        b.silence(true)
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        assertEquals(FirstCheck.Failed(CheckFail.BUS_DISTURBED), theScan().firstCheck)
        assertEquals(1, requests(b).size)
    }

    @Test fun aBoardFaultAfterTheFirstCheckFailsIt() {
        val b = board()
        attach(b)
        recorder.startScan()
        while (requests(b).isEmpty()) pass(1)
        b.status = 0x80
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        assertEquals(FirstCheck.Failed(CheckFail.BOARD_FAULT), theScan().firstCheck)
        assertEquals(1, requests(b).size)
    }

    @Test fun theFirstCheckRunsOnlyUntilItPassedOnce() {
        val b = board()
        attach(b)
        recorder.startScan()
        pass(5_000)
        recorder.pauseScan()
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.USER) }
        // a finished scan: the next one starts with the sweep
        File(folder.root, "scans").listFiles()!!.filter { it.isDirectory }.forEach { dir ->
            val f = File(dir, "scan.json"); f.writeText(f.readText().replace("\"paused: paused\"", "\"done\""))
        }
        recorder.startScan()
        pass(2_000)
        val newest = scans.list().first()
        assertEquals(FirstCheck.NotNeeded, newest.firstCheck)
        assertEquals(2, scans.list().size)
        assertEquals(1, requests(b).count { it == "t7E080201000000000000" })
    }

    @Test fun recordingADriveThenScanningKeepsTheDrive() {
        attach(board())
        recorder.record()
        eventually("recording") { recorder.state.value.recording }
        pass(3_000)
        recorder.startScan()
        eventually("stopped") { !recorder.state.value.recording }
        pass(2_000)
        val drive = drives.list().single()
        assertTrue(drive.ended)
        assertTrue(recorder.scan.value.running)
        recorder.record(); pass(1_000)
        assertFalse("no drive during a scan", recorder.state.value.recording)
    }

    /** A scan ends the drive, but nobody stopped it by hand: driving off afterwards, with the engine never off, is a new one. */
    @Test fun theDriveAfterAScanRecordsItself() {
        recorder.autoRecord(true)
        broadcast.rpm = 800; broadcast.speed = 20
        attach(board())
        eventually("recording itself") { recorder.state.value.recording }
        broadcast.speed = 0; pass(5_000)
        recorder.startScan()
        assertTrue("${recorder.scan.value}", recorder.scan.value.running)
        eventually("stopped") { !recorder.state.value.recording }
        pass(2_000)
        broadcast.speed = 20
        until("the scan pauses") { !recorder.scan.value.running }
        until("the next drive", 10_000) { recorder.state.value.recording }
        assertTrue(recorder.state.value.byItself)
    }

    /** Nobody can tell when a car that can't be read moves off, so nothing is promised. */
    @Test fun aCarThatCannotBeReadIsNotWaitedFor() {
        recorder.autoRecord(true)
        attach(board(lines = Broadcast(listOf(0x111, 0x222, 0x333))))
        recorder.state.value.let { assertTrue("$it", it.strange && !it.awaitsDrive && !it.recording) }
    }

    @Test fun anUnknownCarIsAskedFirst() {
        val other = Broadcast(verna.ids, extra = 0x17C)
        val b = board(lines = other)
        attach(b)
        val s = recorder.scan.value
        assertTrue("$s", s.canStart)
        assertTrue(s.needsAnswers)
        recorder.startScan(); pass(500)
        assertFalse(recorder.scan.value.running)
        assertTrue(recorder.scan.value.needsAnswers)
        recorder.startScan(parked = false, engineRunning = false); pass(500)
        assertFalse(recorder.scan.value.running)
        assertEquals(ScanRefusal.NOT_PARKED, recorder.scan.value.why)
        recorder.startScan(parked = true, engineRunning = true); pass(500)
        assertTrue(recorder.scan.value.running)
        assertFalse(recorder.scan.value.needsAnswers)
        assertEquals(ScanEngine.RUNNING, recorder.scan.value.engine)
        pass(3_000)
        assertEquals("t7DF80201000000000000", requests(b).first())
        assertEquals(ScanEngine.RUNNING, theScan().engine)
        assertEquals(FirstCheck.Passed, theScan().firstCheck)
        assertEquals(listOf("7E0"), theScan().modules)
    }

    /** D54: the long Mode 22 sweep is not part of a scan; it is its own step, started on purpose, with the engine running. */
    @Test fun theLongSweepIsItsOwnStepAndNeedsTheEngine() {
        engine.answer("22F190", 0x62, 0xF1, 0x90, 0x01)
        val b = board()
        attach(b)
        recorder.startScan()
        until("done") { recorder.scan.value.status == ScanStatus.Done }
        val done = recorder.scan.value
        assertTrue("${done.total}", done.total < 2_000)
        assertEquals(listOf(0x7E0), done.progress?.mode22)
        assertTrue(requests(b).none { it == "t7E080322000000000000" || it == "t7E080322F10000000000" })
        val id = theScan().id
        recorder.startScan(scan = id, longSweep = true); pass(500)
        assertFalse("the engine is off", recorder.scan.value.running)
        assertEquals(ScanRefusal.ENGINE_OFF, recorder.scan.value.why)
        broadcast.rpm = 800
        pass(1_000)
        recorder.startScan(scan = id, longSweep = true)
        until("sweeping") { recorder.scan.value.progress?.longAsked ?: 0 > 20 }
        val s = recorder.scan.value
        assertTrue(s.running && s.longSweep)
        assertEquals(4, s.progress?.step)
        assertEquals(dev.cardiag.asking.LongSweep.PER_MODULE, s.progress?.longTotal)
        assertEquals(0x7E0, s.progress?.longModule)
        assertTrue("F100 first", "t7E080322F10000000000" in requests(b))
        assertTrue(theScan().longSweep)
        broadcast.rpm = 0
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.ENGINE_STOPPED) }
        assertEquals(1, scans.list().size)
    }

    /** D54: Continue first asks the car the question that gave the scan its VIN, and goes on only if it is the same. */
    @Test fun continueChecksTheVin() {
        val vin = "MALA851CLHM123456".map { it.code }.toIntArray()
        engine.answer("0900", 0x49, 0x00, 0x40, 0x00, 0x00, 0x00) // type 02, the VIN
        engine.answer("0902", 0x49, 0x02, 0x01, *vin)
        val b = board()
        attach(b)
        recorder.startScan()
        until("the VIN was read") { recorder.settle(); scans.list().firstOrNull()?.let { s -> scans.answers(s.id).any { it.request.payload.contentEquals(byteArrayOf(0x09, 0x02)) } } == true }
        recorder.pauseScan()
        until("paused") { !recorder.scan.value.running }
        val id = theScan().id
        val rows = scans.answers(id).size
        val asked = requests(b).count { it == "t7E080209020000000000" }
        recorder.startScan(scan = id)
        until("going on") { recorder.scan.value.running && !recorder.scan.value.verifying && scans.answers(id).size > rows + 5 }
        assertEquals("asked once more", asked + 1, requests(b).count { it == "t7E080209020000000000" })
        assertEquals("the VIN question is not kept twice", 1, scans.answers(id).count { it.request.payload.contentEquals(byteArrayOf(0x09, 0x02)) })
        recorder.pauseScan()
        until("paused again") { !recorder.scan.value.running }
        // another car of the same model: the same ids, a different VIN
        engine.answer("0902", 0x49, 0x02, 0x01, *"MALA851CLHM654321".map { it.code }.toIntArray())
        val before = scans.answers(id).size
        recorder.startScan(scan = id)
        until("refused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.OTHER_CAR) }
        recorder.settle()
        assertEquals(before, scans.answers(id).size)
        assertEquals(ScanStatus.Paused(PauseWhy.OTHER_CAR), theScan().status)
    }

    /** D54: a scan of another car (its car key differs) is not continued on this one. */
    @Test fun aScanOfAnotherCarIsNotContinued() {
        val store = scans
        val other = store.carFor(setOf(0x100, 0x200, 0x300))
        val w = store.create(dev.cardiag.scan.ScanInfo("", other, wall, ScanEngine.OFF, firstCheck = FirstCheck.Passed, status = ScanStatus.Paused(PauseWhy.USER)))
        w.close()
        val b = board()
        attach(b)
        recorder.startScan(scan = w.id)
        pass(2_000)
        assertFalse(recorder.scan.value.running)
        assertEquals(ScanRefusal.OTHER_CAR, recorder.scan.value.why)
        assertTrue(requests(b).isEmpty())
    }

    /** A Pause pressed while the clerk got a scan ready that it then gave up (another car's): the next scan is not paused by it. */
    @Test fun aPauseForAStartThatNeverBeganDoesNotPauseTheNext() {
        val store = scans
        val other = store.carFor(setOf(0x100, 0x200, 0x300))
        val w = store.create(dev.cardiag.scan.ScanInfo("", other, wall, ScanEngine.OFF, firstCheck = FirstCheck.Passed, status = ScanStatus.Paused(PauseWhy.USER)))
        w.close()
        val gate = java.util.concurrent.CountDownLatch(1)
        current = Recorder(drives, verna, clock, { wall + clock.ms }, scans) { s, state ->
            // holds the clerk back, so that the Pause reaches the reader while the start is still being made ready
            object : ScanClerk(s, clock, { wall + clock.ms }, state) {
                override fun begin(start: Start) { kotlin.concurrent.thread { gate.await(); super.begin(start) } }
            }
        }
        val b = board()
        attach(b)
        recorder.startScan(scan = w.id)
        recorder.pauseScan()
        pass(500)
        gate.countDown()
        until("refused") { !recorder.scan.value.running }
        assertEquals(ScanRefusal.OTHER_CAR, recorder.scan.value.why)
        recorder.startScan()
        until("asking") { requests(b).isNotEmpty() }
        assertTrue(recorder.scan.value.running)
        assertEquals(ScanStatus.Running, recorder.scan.value.status)
    }

    @Test fun aKnownCarWhoseSpeedIsNoLongerHeardPauses() {
        val b = board()
        attach(b)
        recorder.startScan()
        pass(10_000)
        broadcast.noSpeed = true
        until("paused") { recorder.scan.value.status == ScanStatus.Paused(PauseWhy.SPEED_UNKNOWN) }
        assertTrue(listeningAgain(b))
    }

    /** Rows the resumed plan cannot place are moved aside, byte for byte, never deleted. */
    @Test fun aResumeSetsAsideWhatDoesNotFit() {
        val store = scans
        val car = store.carFor(verna.ids.toSet())
        val w = store.create(dev.cardiag.scan.ScanInfo("", car, wall, ScanEngine.OFF, firstCheck = FirstCheck.Passed, status = ScanStatus.Paused(PauseWhy.USER)))
        val check = dev.cardiag.asking.Request.of(0x7E0, 0x01, 0x00)!!
        w.answer(dev.cardiag.asking.Answer(check, Outcome.ANSWERED, null, 6, byteArrayOf(0x41, 0, 0x80.toByte(), 0, 0, 0), 5, 0x7E8))
        for (i in 1..3) w.answer(dev.cardiag.asking.Answer(dev.cardiag.asking.Request.of(0x7A0, 0x21, i)!!, Outcome.ANSWERED, null, 3, byteArrayOf(0x61, i.toByte(), 9), 10L + i, 0x7A8))
        w.close()
        val csv = File(folder.root, "scans/${w.id}/results.csv")
        val rows = csv.readLines()
        val stray = rows.drop(2).joinToString("") { it + "\n" }
        attach(board())
        recorder.startScan(scan = w.id)
        pass(3_000)
        assertEquals(w.id, theScan().id)
        val aside = File(folder.root, "scans/${w.id}/results-set-aside.csv").readText()
        assertEquals(rows[0] + "\n" + stray, aside)
        assertTrue(csv.readLines()[1] == rows[1])
        assertTrue(theScan().notes.toString(), theScan().notes.any { it.startsWith("3 rows after answer 1") })
        // answers reach results.csv on the clerk's thread: wait for the sweep's first one to be written
        until("the sweep's first answer is written") { recorder.settle(); scans.answers(w.id).size > 1 }
        assertTrue("the sweep starts after the first check", scans.answers(w.id)[1].request.to == 0x700)
    }

    /** Asking during drives was turned off by faults: the next scan asks the first check again, whose pass turns it back on. */
    @Test fun aCarWithAskingOffIsCheckedAgain() {
        val store = scans
        val car = store.carFor(verna.ids.toSet())
        store.create(dev.cardiag.scan.ScanInfo("", car, wall - 10_000, ScanEngine.OFF, firstCheck = FirstCheck.Passed, status = ScanStatus.Done)).close()
        store.driveAsked(car, offByFault = true); store.driveAsked(car, offByFault = true)
        assertTrue(store.askingOff(car))
        val b = board()
        attach(b)
        recorder.startScan()
        until("first check passed") { recorder.scan.value.firstCheck == FirstCheck.Passed }
        recorder.pauseScan()
        until("paused") { !recorder.scan.value.running }
        assertEquals("the first check, though the car passed it before", "t7E080201000000000000", requests(b).first())
        assertFalse(store.askingOff(car))
        store.driveAsked(car, offByFault = true)
        assertFalse("the count of faulted drives started again", store.askingOff(car))
    }

    /** The same when the car's newest scan, paused, had skipped the first check: a new scan starts, with it. */
    @Test fun aPausedScanWithoutTheCheckIsNotResumedWhileAskingIsOff() {
        val store = scans
        val car = store.carFor(verna.ids.toSet())
        store.create(dev.cardiag.scan.ScanInfo("", car, wall - 20_000, ScanEngine.OFF, firstCheck = FirstCheck.Passed, status = ScanStatus.Done)).close()
        store.create(dev.cardiag.scan.ScanInfo("", car, wall - 10_000, ScanEngine.OFF, firstCheck = FirstCheck.NotNeeded, status = ScanStatus.Paused(PauseWhy.USER))).close()
        store.setAskingOff(car, true)
        val b = board()
        attach(b)
        recorder.startScan()
        until("first check passed") { recorder.scan.value.firstCheck == FirstCheck.Passed }
        recorder.pauseScan()
        until("paused") { !recorder.scan.value.running }
        assertEquals(3, store.list(car).size)
        assertEquals("t7E080201000000000000", requests(b).first())
        assertFalse(store.askingOff(car))
    }

    @Test fun theFirstCheckVerdict() {
        assertEquals(FirstCheck.Failed(CheckFail.BOARD_FAULT), ScanRun.verdict(fault = true, baseline = 300, windowFrames = 600, windowMs = 2_000))
        assertEquals(FirstCheck.Failed(CheckFail.BUS_DISTURBED), ScanRun.verdict(false, 300, 200, 2_000))
        assertNull(ScanRun.verdict(false, 300, 300, 2_000))
        assertNull("no rate before, frames after", ScanRun.verdict(false, 0, 5, 2_000))
        assertEquals("nothing before or after", FirstCheck.Failed(CheckFail.BUS_DISTURBED), ScanRun.verdict(false, 0, 0, 2_000))
    }

    private companion object { const val ENGINE_SPEED_ID = 0x316 }
}
