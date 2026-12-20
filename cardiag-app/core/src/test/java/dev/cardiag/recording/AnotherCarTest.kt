package dev.cardiag.recording

import dev.cardiag.board.FakeClock
import dev.cardiag.board.SlcanParser
import dev.cardiag.board.readCanlog
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveStats
import dev.cardiag.live.RecorderStrip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * A car that is not the one in the profile, yet sends the very message that holds the engine speed
 * there. Nothing may be read out of it; everything must be recorded, shown and shared.
 */
class AnotherCarTest {
    @get:Rule val folder = TemporaryFolder()
    private val verna = CarProfile.verna()
    private val store by lazy { DriveStore(folder.root, "0.1") { Long.MAX_VALUE } }
    private val lines = javaClass.getResourceAsStream("/pull.log")!!.use { readCanlog(it) }
        .map { it.copy(text = it.text.replace("t2C0", "t17C").replace("t545", "t546")) }

    private fun drive() = store.create(1, 1011, demo = false).run {
        for (l in lines) frame(l.tMs, l.text.toByteArray(), l.text.length)
        val reply = "t7E8810144902014D414C"
        frame(lines.last().tMs, reply.toByteArray(), reply.length)
        for (long in listOf("T18FEF10080102030405060708", "T18DAF11080102030405060708")) frame(lines.last().tMs, long.toByteArray(), long.length)
        close()
        store.list().single()
    }

    @Test fun liveNothingIsReadOutOfIt() {
        val clock = FakeClock(0)
        val strip = RecorderStrip(); val history = LineHistory()
        val stats = LiveStats(verna, strip, history, clock)
        val parser = SlcanParser(stats)
        for (l in lines) {
            clock.ms = l.tMs
            val bytes = (l.text + "\r").toByteArray()
            parser.feed(bytes, bytes.size)
            stats.snapshot().let { assertTrue("at ${l.tMs}", it.engine == null && it.speed == null && it.effort == null && it.coolant == null) }
        }
        val s = stats.snapshot()
        assertEquals(false, s.known); assertEquals(17, s.types)
        assertTrue("${s.framesPerSecond}", s.framesPerSecond > 1_000)
        assertEquals(LineHistory.Window().also { history.read(0, it) }.count, 0)
        assertTrue(0x17C in strip.ids && strip.heard(0x17C))
        assertNull(stats.warmAtMs)
    }

    /** Only the car's end of the adapter is moved, so the phone never sees a new connection. */
    @Test fun movedFromTheKnownCarWithoutANewConnection() {
        val clock = FakeClock(0)
        val strip = RecorderStrip(); val history = LineHistory()
        val stats = LiveStats(verna, strip, history, clock)
        val parser = SlcanParser(stats)
        fun play(fromMs: Long, all: List<dev.cardiag.board.TimedLine>, each: () -> Unit = {}) {
            for (l in all) { clock.ms = fromMs + l.tMs; val bytes = (l.text + "\r").toByteArray(); parser.feed(bytes, bytes.size); each() }
        }
        val known = javaClass.getResourceAsStream("/pull.log")!!.use { readCanlog(it) }
        play(0, known)
        assertEquals(true, stats.snapshot().known)
        val later = clock.ms + 30_000
        play(later, lines) { stats.snapshot().let { assertTrue(it.known != true && it.engine == null && it.coolant == null) } }
        assertEquals(false, stats.snapshot().known)
        play(clock.ms + 30_000, known)
        assertEquals("and back again", true, stats.snapshot().known)
        assertTrue(stats.snapshot().engine!! > 0)
    }

    /** Both cars within one drive: the share must not say that the second one's bytes mean what the first one's do. */
    @Test fun twoCarsInOneDriveAreNotTakenForTheKnownOne() {
        val known = javaClass.getResourceAsStream("/pull.log")!!.use { readCanlog(it) }
        val id = store.create(1, 1011, demo = false).run {
            for (l in known) frame(l.tMs, l.text.toByteArray(), l.text.length)
            for (l in lines) frame(40_000 + l.tMs, l.text.toByteArray(), l.text.length)
            close(); id
        }
        assertEquals(false, store.check(id, verna, whole = true).known)
        val player = DrivePlayer(store.list().single(), store, verna) { read -> read() }
        player.hold(5_000); assertTrue("the first part still plays", player.snapshot().engine!! > 0)
        player.hold(45_000); assertNull(player.snapshot().engine)
    }

    @Test fun playedAgainItShowsItsMessages() {
        val player = DrivePlayer(drive(), store, verna) { read -> read() }
        player.hold(5_000)
        val s = player.snapshot()
        assertEquals(false, s.known); assertNull(s.engine)
        assertTrue("${s.framesPerSecond}", s.framesPerSecond in 1_000..1_150)
        val ticks = RecorderStrip.Ticks()
        player.strip.read(0x17C, 4_000, ticks, untilMs = 5_000)
        assertTrue("${ticks.count}", ticks.count > 10)
    }

    @Test fun itsLineStaysFlat() = assertTrue(DriveShapes(store, verna).of(drive()).rpm.all { it == 0f })

    @Test fun sharedItHoldsWhatTheCarBroadcastAndNoFalseMeanings() {
        val out = ByteArrayOutputStream()
        store.share(drive().id, verna, out)
        val zip = ZipInputStream(ByteArrayInputStream(out.toByteArray()))
        val files = generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
        assertTrue("signals.json" !in files)
        val log = files.getValue("raw.log").lines().filter { it.isNotEmpty() && it[0] != '#' }
        assertEquals("long ids too", lines.size + 1, log.size)
        assertTrue("answers to a tester stay on the phone", log.none { " t7E8" in it || " T18DA" in it })
    }

    @Test fun theKnownCarIsSharedWithWhatItsBytesMean() {
        store.create(1, 1011, demo = false).run {
            for (l in javaClass.getResourceAsStream("/pull.log")!!.use { readCanlog(it) }) frame(l.tMs, l.text.toByteArray(), l.text.length)
            close()
        }
        val out = ByteArrayOutputStream()
        store.share(store.list().single().id, verna, out)
        val zip = ZipInputStream(ByteArrayInputStream(out.toByteArray()))
        assertTrue("signals.json" in generateSequence { zip.nextEntry }.map { it.name })
    }
}
