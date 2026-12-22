package dev.cardiag.live

import dev.cardiag.board.BoardListener
import dev.cardiag.board.SlcanParser
import dev.cardiag.car.CarProfile
import dev.cardiag.coach.Moment
import dev.cardiag.coach.MomentMaker
import dev.cardiag.coach.Motion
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
            val t = now()
            if (state.hear(id, data, length, t) && id == state.engine.id) out(state.moment(t))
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

    @Test fun samplesPlay() {
        for (id in SampleDrive.ids()) {
            var count = 0
            var t = 0L
            SampleDrive.play(id, Feeder(CarState(profile), { t }) { count++ }, null) { t = it }
            assertTrue("$id: $count moments", count >= 10_000)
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

    /** The same moments the coach's own moment maker gave, message for message, on every capture and recorded drive. */
    @Test fun sameMomentsAsTheMomentMaker() {
        fun compare(name: String, feed: (BoardListener, (Long) -> Unit) -> Unit) {
            var t = 0L
            val made = mutableListOf<Moment>()
            val maker = MomentMaker(profile, Motion(), { made += it }, { t }).also { it.decoding = true }
            val ours = mutableListOf<CarMoment>()
            val state = Feeder(CarState(profile), { t }) { ours += it }
            val both = object : BoardListener {
                override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                    maker.onFrame(id, data, length, line, lineLength)
                    state.onFrame(id, data, length, line, lineLength)
                }
                override fun onReply(text: String) = Unit
                override fun onRefused() = Unit
                override fun onDamaged() = Unit
            }
            feed(both) { t = it }
            assertTrue("$name: ${made.size} moments", made.isNotEmpty())
            assertEquals(name, made.map { CarMoment(it.tMs, it.rpm, it.kmh, it.effort, it.pedal, it.coolant, it.clutch, it.brake) }, ours)
        }
        for (capture in listOf("/idling.log", "/pull.log", "/engine-off.log")) compare(capture) { into, at -> play(capture, into, at) }
        for (id in SampleDrive.ids()) compare(id) { into, at -> SampleDrive.play(id, into, null, at) }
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

    @Test fun aCarNoLongerRightForgetsItsValues() {
        introduce()
        frame(engineId, "211B5C0C1B100000")
        assertNotNull(car.moment(clock).rpm)
        // a type this car never sends: it is not the car after all
        frame(0x123)
        assertTrue(car.lost)
        assertEquals(false, car.known)
        assertNull(car.moment(clock).rpm)
    }
}
