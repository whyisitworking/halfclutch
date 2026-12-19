package dev.cardiag.live

import dev.cardiag.board.FakeClock
import dev.cardiag.board.SlcanParser
import dev.cardiag.board.readCanlog
import dev.cardiag.car.CarProfile
import dev.cardiag.ui.RecorderStrip
import dev.cardiag.ui.engine.LineHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LiveStatsTest {
    private val verna = CarProfile.load(File("src/main/assets/verna.json").readText())
    private val clock = FakeClock(1_000)
    private val strip = RecorderStrip(verna.ids)
    private val history = LineHistory()
    private val stats = LiveStats(verna, strip, history, clock)

    private fun play(capture: String) {
        val parser = SlcanParser(stats)
        for (l in javaClass.getResourceAsStream(capture)!!.use { readCanlog(it) }) {
            clock.ms = 1_000 + l.tMs
            val b = (l.text + "\r").toByteArray()
            parser.feed(b, b.size)
        }
    }

    @Test fun engineOffCapture() {
        play("/engine-off.log")
        val s = stats.snapshot(clock.ms)
        assertEquals(16_091, s.frames)
        assertEquals(17, s.types)
        assertEquals(0, s.errors)
        assertTrue("${s.framesPerSecond}", s.framesPerSecond in 1_050..1_100)
        assertTrue(s.likelySpeed)
        assertEquals(0f, s.engineRpm!!, 0f)
        assertNull(s.load); assertNull(s.railBar); assertNull(s.coolantC); assertNull(s.egr)
    }

    @Test fun idlingCaptureMovesTheLine() {
        play("/idling.log")
        val window = LineHistory.Window()
        history.read(0, window)
        assertTrue(window.count > 100 && window.rpm.take(window.count).all { it in 789f..793f })
        val ticks = RecorderStrip.Ticks()
        strip.read(0, 0, ticks)
        assertTrue("${ticks.count}", ticks.count in 45..55)
    }

    @Test fun aSilentBusStopsTheEngine() {
        play("/idling.log")
        val s = stats.snapshot(clock.ms + 1_500)
        assertEquals(0, s.framesPerSecond)
        assertNull(s.engineRpm)
        assertEquals(3_219, s.frames)
    }

    @Test fun droppedFramesAreErrors() {
        stats.onStatus(0x00); stats.onStatus(0x01)
        assertEquals(1, stats.snapshot(clock.ms).errors)
    }

    @Test fun resetStartsCountingAgain() {
        play("/idling.log")
        stats.reset()
        val s = stats.snapshot(clock.ms)
        assertEquals(0, s.frames); assertEquals(0, s.types); assertNull(s.engineRpm)
    }
}
