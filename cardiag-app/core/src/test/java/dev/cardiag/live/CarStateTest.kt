package dev.cardiag.live

import dev.cardiag.board.BoardListener
import dev.cardiag.board.SlcanParser
import dev.cardiag.car.CarProfile
import dev.cardiag.coach.SampleDrive
import dev.cardiag.files.Canlog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarStateTest {
    private val profile = CarProfile.verna()
    private var clock = 0L
    private val car = CarState(profile)
    private val moments = mutableListOf<CarMoment>()
    private val engineId = profile.engineSpeed!!.id
    private val pedalId = profile.pedal!!.id

    /** Feeds [state] as its owners do, and keeps a moment at each engine-speed message of the known car. */
    private class Feeder(val state: CarState, val now: () -> Long, val out: (CarMoment) -> Unit) : BoardListener {
        override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
            state.heard(id, data, length, now())?.let(out)
        }
        override fun onReply(text: String) = Unit
        override fun onRefused() = Unit
        override fun onDamaged() = Unit
    }

    private val parser = SlcanParser(Feeder(car, { clock }) { moments += it })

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

    @Test fun knowsTheCar() {
        assertNull(car.known)
        introduce()
        assertEquals(true, car.known)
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

    /** Every sample makes moments of the known car, in time order, with the engine turning and the car moving. */
    @Test fun samplesPlay() {
        for (id in SampleDrive.ids()) {
            val got = ArrayList<CarMoment>()
            var t = 0L
            SampleDrive.play(id, Feeder(CarState(profile), { t }) { got += it }, { _, _, _, _, _, _, _ -> }) { t = it }
            assertTrue("$id: ${got.size} moments", got.size >= 10_000)
            assertTrue(id, got.zipWithNext().all { (a, b) -> b.tMs >= a.tMs })
            assertTrue(id, got.all { it.rpm != null })
            assertTrue(id, got.any { (it.rpm ?: 0f) > 1_000f })
            assertTrue(id, got.any { (it.kmh ?: 0f) > 5f })
        }
    }

    private fun play(capture: String, into: BoardListener, clock: (Long) -> Unit) {
        val parser = SlcanParser(into)
        for (l in javaClass.getResourceAsStream(capture)!!.use { Canlog.read(it) }) {
            clock(l.tMs)
            val b = (l.text + "\r").toByteArray()
            parser.feed(b, b.size)
        }
    }

    /** Fifteen seconds around the hardest pull of the first real drive. */
    @Test fun aRealPull() {
        play("/pull.log", Feeder(car, { clock }) { moments += it }) { clock = it }
        val m = car.moment(clock)
        assertTrue("${m.kmh}", m.kmh!! in 50f..60f)
        assertTrue("${m.coolant}", m.coolant!! in 80f..95f)
        assertTrue(moments.maxOf { it.rpm!! } in 3_450f..3_550f)
    }

    @Test fun engineOffReadsNoEffort() {
        play("/engine-off.log", Feeder(car, { clock }) { moments += it }) { clock = it }
        val m = car.moment(clock)
        assertEquals(0f, m.rpm!!, 0f)
        // with the engine stopped the torque byte reads about 52 %
        assertEquals(0f, m.effort!!, 0f)
    }

    @Test fun aSilentBusForgetsNothingButGivesNothing() {
        play("/idling.log", Feeder(car, { clock }) { moments += it }) { clock = it }
        val m = car.moment(clock + 1_500)
        assertNull(m.rpm); assertNull(m.kmh); assertNull(m.effort)
    }

    @Test fun resetForgetsTheCar() {
        play("/idling.log", Feeder(car, { clock }) { moments += it }) { clock = it }
        car.reset()
        assertNull(car.known)
        assertNull(car.moment(clock).rpm)
    }

    /** A past drive keeps its values: a 2 s gap in the messages leaves what came before it to be asked for. */
    @Test fun aReplayKeepsValuesBeforeAGap() {
        val past = CarState(profile, keepMs = 60_000)
        val parser = SlcanParser(Feeder(past, { clock }) { moments += it })
        fun send(id: Int, hex: String) { val text = "t%03X8%s\r".format(id, hex); parser.feed(text.toByteArray(), text.length) }
        for (id in profile.ids) { send(id, "0000000000000000"); clock += 1 }
        repeat(20) { send(engineId, "211B5C0C1B100000"); clock += 50 }
        val before = clock - 100
        clock += 2_500
        for (id in profile.ids) { send(id, "0000000000000000"); clock += 1 }
        assertNotNull(past.moment(before).rpm)
        assertEquals(791f, past.moment(before).rpm!!, 0f)
    }

    /** The see-through car shows a past moment's pedals as they were then, not as they were last (D78). */
    @Test fun aPastMomentHasItsOwnPedals() {
        val past = CarState(profile, keepMs = 60_000)
        val parser = SlcanParser(Feeder(past, { clock }) { moments += it })
        fun send(id: Int, hex: String = "0000000000000000") { val text = "t%03X8%s\r".format(id, hex); parser.feed(text.toByteArray(), text.length) }
        for (id in profile.ids) { send(id); clock += 1 }
        val from = clock
        while (clock < from + 20_000) {
            // the clutch goes down at 10 s and comes up at 12 s, and the accelerator does the opposite
            send(pedalId, if (clock - from in 10_000 until 12_000) "0000008000000000" else "0000000000004000")
            send(engineId, "211B5C0C1B100000")
            clock += 10
        }
        fun at(ms: Long) = past.moment(from + ms)
        assertEquals(listOf(false, true, false), listOf(9_000L, 11_000L, 13_000L).map { at(it).clutch })
        assertEquals(0f, at(11_000).pedal!!, 0f)
        assertEquals(25f, at(9_000).pedal!!, .1f)
        assertEquals(false, at(11_000).brake)
    }

    @Test fun aCarNoLongerRightForgetsItsValues() {
        introduce()
        // the car is known only after its last type, so every signal is heard once more
        for (id in profile.ids) frame(id)
        frame(engineId, "211B5C0C1B100000")
        val heard = car.moment(clock)
        assertTrue("$heard", listOf(heard.rpm, heard.kmh, heard.effort, heard.pedal, heard.coolant, heard.clutch, heard.brake).all { it != null })
        // a type this car never sends: it is not the car after all
        frame(0x123)
        assertTrue(car.lost)
        assertEquals(false, car.known)
        // at the very same moment, so nothing is merely too old: every value was forgotten
        assertEquals(CarMoment(clock, null, null, null, null, null, null, null), car.moment(clock))
    }

    /** A past drive forgets its kept values too: no earlier moment can be asked for after the car was lost. */
    @Test fun aReplayNoLongerRightForgetsWhatItKept() {
        val past = CarState(profile, keepMs = 60_000)
        val parser = SlcanParser(Feeder(past, { clock }) { moments += it })
        fun send(id: Int, hex: String = "0000000000000000") { val text = "t%03X8%s\r".format(id, hex); parser.feed(text.toByteArray(), text.length) }
        for (id in profile.ids) { send(id); clock += 1 }
        repeat(20) { send(engineId, "211B5C0C1B100000"); clock += 50 }
        val before = clock - 500
        assertNotNull(past.moment(before).rpm)
        send(0x123)
        assertTrue(past.lost)
        assertNull(past.moment(before).rpm)
        assertNull(past.moment(before).kmh)
        assertNull(past.moment(before).coolant)
        assertNull(past.moment(before).clutch)
    }
}
