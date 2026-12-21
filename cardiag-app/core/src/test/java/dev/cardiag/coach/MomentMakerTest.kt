package dev.cardiag.coach

import dev.cardiag.board.SlcanParser
import dev.cardiag.car.CarProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentMakerTest {
    private val profile = CarProfile.verna()
    private var clock = 0L
    private val moments = mutableListOf<Moment>()
    private val maker = MomentMaker(profile, Motion(), { moments += it }, { clock }).also { it.decoding = true }
    private val parser = SlcanParser(maker)
    private val engineId = profile.engineSpeed!!.id
    private val pedalId = profile.pedal!!.id

    private fun frame(id: Int, hex: String = "0000000000000000") {
        val text = "t%03X8%s\r".format(id, hex)
        parser.feed(text.toByteArray(), text.length)
    }

    /** One message of every type, so that the car is known. */
    private fun introduce() {
        for (id in profile.ids) { frame(id); clock += 1 }
    }

    @Test fun momentPerEngineMessage() {
        introduce()
        moments.clear()
        repeat(3) { frame(engineId, "211B5C0C1B100000"); clock += 10 }
        assertEquals(3, moments.size)
        assertEquals(791f, moments[0].rpm!!, 0f)
    }

    @Test fun notDecodingStillKnowsTheCar() {
        maker.decoding = false
        introduce()
        assertEquals(true, maker.known)
        frame(engineId, "211B5C0C1B100000")
        assertTrue(moments.isEmpty())
    }

    @Test fun clutchFrom329() {
        introduce()
        moments.clear()
        frame(pedalId, "0000008000000000")
        frame(engineId)
        assertEquals(true, moments.single().clutch)
        assertEquals(false, moments.single().brake)
    }

    @Test fun staleBecomesNull() {
        introduce()
        moments.clear()
        frame(pedalId, "0000000000400000")
        clock += 500
        frame(engineId)
        assertTrue(moments.last().pedal != null)
        clock += 700
        frame(engineId)
        assertNull(moments.last().pedal)
        assertNull(moments.last().clutch)
    }

    @Test fun unknownCarGivesNothing() {
        // only some of the car's types, then a stranger
        for (id in profile.ids.take(5)) frame(id)
        frame(0x123)
        repeat(5) { frame(engineId); clock += 10 }
        assertTrue(moments.isEmpty())
    }

    @Test fun samplesPlay() {
        val drives = SampleDrive.ids()
        assertTrue(drives.isNotEmpty())
        for (id in drives) {
            var count = 0
            var sawMotion = false
            val motion = Motion()
            var t = 0L
            val m = MomentMaker(profile, motion, { count++; if (it.turning != null) sawMotion = true }, { t }).also { it.decoding = true }
            SampleDrive.play(id, m, motion) { t = it }
            assertTrue("$id: $count moments", count >= 10_000)
            assertTrue("$id: motion", sawMotion)
        }
    }
}
