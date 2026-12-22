package dev.cardiag.live

import dev.cardiag.board.BoardListener
import dev.cardiag.board.FakeClock
import dev.cardiag.board.SlcanParser
import dev.cardiag.car.CarProfile
import dev.cardiag.files.Canlog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStatsTest {
    private val verna = CarProfile.verna()
    private val clock = FakeClock(1_000)
    private val history = LineHistory()
    private val stats = LiveStats(verna, history, clock)

    private fun play(capture: String) {
        val parser = SlcanParser(stats)
        for (l in javaClass.getResourceAsStream(capture)!!.use { Canlog.read(it) }) {
            clock.ms = 1_000 + l.tMs
            val b = (l.text + "\r").toByteArray()
            parser.feed(b, b.size)
        }
    }

    @Test fun engineOffCapture() {
        play("/engine-off.log")
        val s = stats.snapshot(clock.ms)
        assertEquals(17, s.types)
        assertEquals(0, s.errors)
        assertTrue("${s.framesPerSecond}", s.framesPerSecond in 1_050..1_100)
        assertEquals(0f, s.engine!!, 0f)
        // with the engine stopped the torque byte reads about 52 %, which would paint the screen red
        assertEquals(0f, s.effort!!, 0f)
        val window = LineHistory.Window()
        history.read(0, window)
        assertTrue(window.load.take(window.count).all { it == 0f })
        assertNull("not read from the bus", s.egr)
    }

    @Test fun idsComeFromTheCheckAfterTenSeconds() {
        assertNull(stats.broadcastIds())
        play("/engine-off.log")
        assertEquals(verna.ids.toSet(), stats.broadcastIds())
    }

    /** Fifteen seconds around the hardest pull of the first real drive. */
    @Test fun aRealPull() {
        play("/pull.log")
        val s = stats.snapshot(clock.ms)
        assertTrue("${s.speed}", s.speed!! in 50f..60f)
        assertTrue("${s.coolant}", s.coolant!! in 80f..95f)
        val window = LineHistory.Window()
        history.read(0, window)
        val rpm = window.rpm.take(window.count); val effort = window.load.take(window.count)
        assertTrue("${rpm.max()}", rpm.max() in 3_450f..3_550f)
        assertTrue("${effort.max()}", effort.max() in .55f..1f)
        assertTrue(effort.none { it.isNaN() })
    }

    @Test fun idlingCaptureMovesTheLine() {
        play("/idling.log")
        val window = LineHistory.Window()
        history.read(0, window)
        assertTrue(window.count > 80 && window.rpm.take(window.count).all { it in 789f..793f })
    }

    @Test fun aSilentBusStopsTheEngine() {
        play("/idling.log")
        val s = stats.snapshot(clock.ms + 1_500)
        assertEquals(0, s.framesPerSecond)
        assertNull(s.engine); assertNull(s.speed); assertNull(s.effort)
    }

    @Test fun droppedFramesAreErrors() {
        stats.onStatus(0x00); stats.onStatus(0x01)
        assertEquals(1, stats.snapshot(clock.ms).errors)
    }

    @Test fun resetStartsCountingAgain() {
        play("/idling.log")
        stats.reset()
        val s = stats.snapshot(clock.ms)
        assertEquals(0, s.types); assertNull(s.engine)
    }

    private fun meetTheCar() = verna.ids.forEach { if (it != verna.coolant!!.id) stats.onFrame(it, ByteArray(8), 8, ByteArray(0), 0) }

    @Test fun saysOnceWhenTheEngineHasWarmedUp() {
        fun coolant(c: Int) { clock.ms += 10; stats.onFrame(0x329, byteArrayOf(0, ((c + 48) / .75).toInt().toByte(), 0, 0, 0, 0, 0, 0), 8, ByteArray(0), 0) }
        meetTheCar()
        for (c in 40..84) coolant(c)
        assertNull(stats.warmAtMs)
        coolant(87)
        val at = stats.warmAtMs
        assertEquals(clock.ms, at)
        coolant(60); coolant(90)
        assertEquals(at, stats.warmAtMs)
    }

    @Test fun anEngineThatWasAlreadyWarmIsNoNews() {
        meetTheCar()
        for (c in listOf(86, 90, 84, 92)) { clock.ms += 10; stats.onFrame(0x329, byteArrayOf(0, ((c + 48) / .75).toInt().toByte(), 0, 0, 0, 0, 0, 0), 8, ByteArray(0), 0) }
        assertNull(stats.warmAtMs)
    }

    @Test fun damagedLinesAreErrors() {
        stats.onDamaged()
        assertEquals(1, stats.snapshot(clock.ms).errors)
    }

    /** What the coach hears: every message with whether the car is known, and a moment at each engine speed of the known car. */
    @Test fun aListenerHearsTheCar() {
        val heard = mutableListOf<Pair<Long, Boolean?>>()
        val moments = mutableListOf<CarMoment>()
        val listener = object : CarListener {
            override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) {
                check(!Thread.holdsLock(stats)) { "told under the lock" }
                heard += tMs to known
                moment?.let(moments::add)
            }
        }
        var frames = 0
        val parser = SlcanParser(object : BoardListener by stats {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                frames++
                stats.onFrame(id, data, length, line, lineLength, listener)
            }
        })
        for (l in javaClass.getResourceAsStream("/idling.log")!!.use { Canlog.read(it) }) {
            clock.ms = 1_000 + l.tMs
            val b = (l.text + "\r").toByteArray()
            parser.feed(b, b.size)
        }
        assertEquals(frames, heard.size)
        assertEquals(stats.lastFrameAt, heard.last().first)
        assertEquals(true, heard.last().second)
        assertTrue(moments.size > 80 && moments.all { it.rpm!! in 789f..793f })
        // the screen sees the same car
        assertEquals(stats.snapshot(moments.last().tMs).engine, moments.last().rpm)
    }
}
