package dev.cardiag.recording

import dev.cardiag.board.FakeClock
import dev.cardiag.board.SlcanParser
import dev.cardiag.board.TimedLine
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.Mark
import dev.cardiag.files.Canlog
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveStats
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DrivePlayerTest {
    @get:Rule val folder = TemporaryFolder()
    private val verna = CarProfile.verna()
    private val store by lazy { DriveStore(folder.root, "0.1") { Long.MAX_VALUE } }
    private val pull = javaClass.getResourceAsStream("/pull.log")!!.use { Canlog.read(it) }
    private val length = pull.last().tMs
    private var player: DrivePlayer? = null

    @After fun end() { player?.close() }

    private fun record(lines: List<TimedLine> = pull, marks: List<Long> = emptyList()) {
        store.create(1, 1011, demo = false).run {
            for (l in lines) frame(l.tMs, l.text.toByteArray(), l.text.length)
            for (m in marks) mark(Mark(m, "you", "button"))
            close()
        }
    }

    private fun play(lines: List<TimedLine> = pull, marks: List<Long> = emptyList()): DrivePlayer {
        record(lines, marks)
        return DrivePlayer(store.list().single(), store, verna).also { player = it }
    }

    /** Until the whole drive has been read. */
    private fun DrivePlayer.read() = apply {
        val at = positionMs
        hold(lengthMs)
        val giveUp = System.nanoTime() + 20_000_000_000
        while (waiting) { check(System.nanoTime() < giveUp) { "never read" }; Thread.sleep(1) }
        Thread.sleep(20) // the last message and the end come together
        hold(at); letGo()
    }

    /** The point of it all: a past moment looks as it did live. */
    @Test fun anyMomentLooksAsItDidLive() {
        val p = play().read()
        val clock = FakeClock(0)
        val history = LineHistory()
        val live = LiveStats(verna, history, clock)
        val parser = SlcanParser(live)
        var due = 2_500L // a live car takes a second to be recognised, a past one is known from the start
        val a = LineHistory.Window(); val b = LineHistory.Window()
        for (l in pull) {
            while (l.tMs > due) {
                clock.ms = due
                val was = live.snapshot(); p.hold(due); val now = p.snapshot()
                // values of a past drive are kept twenty times a second
                assertEquals(was.engine!!, now.engine!!, 60f); assertEquals(was.speed!!, now.speed!!, 1f)
                assertEquals(was.effort!!, now.effort!!, .12f); assertEquals(was.coolant!!, now.coolant!!, 1f)
                history.read(due - 1_000, a); p.history.read(due - 1_000, b, untilMs = due)
                assertEquals(a.tMs.take(a.count), b.tMs.take(b.count)); assertEquals(a.rpm.take(a.count), b.rpm.take(b.count))
                assertEquals(a.load.take(a.count), b.load.take(b.count))
                due += 500
            }
            clock.ms = l.tMs
            val bytes = (l.text + "\r").toByteArray()
            parser.feed(bytes, bytes.size)
        }
        assertTrue("$due", due > 10_000)
    }

    @Test fun playsByItselfAndStopsAtTheEnd() {
        val p = play().read()
        assertFalse("opened at rest", p.playing.value)
        p.play()
        assertTrue(p.moves)
        assertEquals(0, p.advance(50_000))
        assertEquals(500, p.advance(50_500))
        var t = 50_500L
        while (p.playing.value && t < 200_000) p.advance(++t)
        assertEquals(length, p.positionMs)
        assertEquals("real time", length, t - 50_000)
        assertFalse(p.playing.value)
        p.play()
        assertEquals("starts over", 0, p.positionMs)
    }

    @Test fun pausedTimeStandsStill() {
        val p = play().read().apply { play() }
        p.advance(1_000); p.advance(1_500); p.pause()
        assertEquals(500, p.advance(9_000))
        p.play()
        assertEquals(516, p.advance(9_016))
    }

    @Test fun goesWhereTheFingerIsAndOnFromThere() {
        val p = play().read().apply { play() }
        p.advance(1_000)
        p.hold(8_000)
        assertEquals("it waits for the finger", 8_000, p.advance(1_500))
        p.hold(3_000); p.letGo()
        assertEquals("time before the finger left does not count", 3_000, p.advance(1_900))
        assertEquals(3_100, p.advance(2_000))
        p.hold(-5); assertEquals(0, p.positionMs)
        p.hold(length + 5); assertEquals(length, p.positionMs)
    }

    /** A phone that slept, or an app left behind, must not skip part of the drive. */
    @Test fun aLongSilenceOfTheClockIsNotPlayed() {
        val p = play().read().apply { play() }
        p.advance(1_000)
        assertEquals(0, p.advance(600_000))
        assertEquals(1_000, p.advance(601_000))
    }

    @Test fun showsYourMarksAndNothingWhereNothingWasRecorded() {
        val p = play(pull.filter { it.tMs !in 5_000L..8_000L }, marks = listOf(2_000, 9_000)).read()
        assertEquals(listOf(2_000L, 9_000L), p.flags().map { it.tMs })
        p.hold(7_000); assertNull(p.snapshot().engine)
        p.hold(9_000); assertTrue(p.snapshot().engine!! > 0)
    }

    @Test fun aPastDriveCanBeMarkedAsItPlays() {
        val p = play(marks = listOf(2_000, 9_000)).read()
        p.hold(4_000)
        assertFalse("held", p.moves)
        assertTrue(p.mark())
        assertEquals(listOf(2_000L, 4_000L, 9_000L), p.flags().map { it.tMs })
        assertEquals(listOf(2_000L, 9_000L, 4_000L), store.marks(p.drive.id).map { it.tMs })
    }

    @Test fun anEmptyDriveCanBeOpened() {
        val p = play(emptyList()).read().apply { play() }
        assertNull(p.snapshot().engine)
        p.advance(0); p.advance(100)
        assertFalse(p.playing.value)
    }

    @Test fun theVeryFirstMomentAlreadyHasValues() {
        val p = play(pull.filter { it.tMs > 20 }).read()
        assertEquals(0, p.positionMs)
        assertTrue(p.snapshot().engine!! > 0)
    }

    /** Opened, and nothing read yet; [read] then reads it all. */
    private inner class Unread {
        lateinit var read: () -> Unit
        val player = run { record(); DrivePlayer(store.list().single(), store, verna) { read = it } }.apply { play() }
    }

    @Test fun timeWaitsForWhatHasNotBeenRead() {
        val unread = Unread(); val p = unread.player
        assertTrue(p.waiting)
        p.advance(1_000); assertEquals(0, p.advance(1_500))
        p.hold(9_000); p.letGo()
        p.advance(2_000); assertEquals(9_000, p.advance(2_500))
        assertNull(p.snapshot().engine)
        unread.read()
        assertFalse(p.waiting)
        assertTrue(p.snapshot().engine!! > 0)
        assertEquals(9_100, p.advance(2_600))
    }

    @Test fun onceClosedItStaysStillAndIsReadNoFurther() {
        val unread = Unread(); val p = unread.player
        p.close(); p.play()
        assertFalse(p.playing.value)
        unread.read()
        p.hold(5_000); assertNull(p.snapshot().engine)
    }


    /** The same as in the car: a moment and words can be added to a drive long after it, and are there the next time. */
    @Test fun marksAndWordsAreKeptWithThePastDrive() {
        val p = play(marks = listOf(4_000)).read()
        p.hold(2_000)
        assertTrue(p.mark())
        p.keep(2_000, ShortArray(1_600))
        assertEquals(listOf(2_000L, 4_000L), p.marks.value.map { it.tMs })
        assertEquals(DrivePlayer.Notes(marks = 1, words = 1), p.notes.value)
        assertEquals(setOf(2_000L, 4_000L), store.marks(p.drive.id).map { it.tMs }.toSet())
        assertTrue(store.wordsFile(p.drive.id, 2_000).length() > 3_200)
        p.close()
        assertFalse("nothing is kept once it is closed", p.open)
    }

    /** What the first coach marked by itself is not the driver's moment. */
    @Test fun onlyTheDriversMarksAreShown() {
        store.create(1, 1011, demo = false).run {
            for (l in pull) frame(l.tMs, l.text.toByteArray(), l.text.length)
            mark(Mark(1_000, "coach", "remark")); mark(Mark(3_000, "you", "button")); close()
        }
        val p = DrivePlayer(store.list().single(), store, verna).also { player = it }.read()
        assertEquals(listOf(3_000L), p.marks.value.map { it.tMs })
    }

    /** A crash cut the last row short: a mark made afterwards must not be lost with it. */
    @Test fun aMarkAfterARowCutShortIsKept() {
        record(marks = listOf(1_000, 2_000))
        val id = store.list().single().id
        val file = folder.root.walk().single { it.name == "marks.jsonl" }
        file.writeBytes(file.readBytes().dropLast(5).toByteArray())
        store.mark(id, Mark(3_000, "you", "button"))
        assertEquals(listOf(1_000L, 3_000L), store.marks(id).map { it.tMs })
    }
}
