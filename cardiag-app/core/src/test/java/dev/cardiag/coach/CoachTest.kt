package dev.cardiag.coach

import dev.cardiag.board.SlcanParser
import dev.cardiag.car.CarProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoachTest {
    @get:Rule val folder = TemporaryFolder()
    private val profile = CarProfile.verna()
    private var clock = 0L
    private val store by lazy { SummaryStore(folder.root.resolve("coach-summary.json")) }
    private val voice = FakeVoice()
    private val coach by lazy { Coach(profile, RuleBook.load(), store, voice, { clock }, { "at$it" }) }
    private val parser by lazy { SlcanParser(coach) }
    private val engineId = profile.engineSpeed!!.id
    private val state get() = coach.state.value

    /** Finishes every phrase at once. */
    private class FakeVoice : CoachVoice {
        val said = mutableListOf<String>()
        override fun say(text: String, done: (ok: Boolean) -> Unit) { said += text; done(true) }
        override fun stop() = Unit
    }

    private fun frame(id: Int, hex: String = "0000000000000000") {
        val text = "t%03X8%s\r".format(id, hex)
        parser.feed(text.toByteArray(), text.length)
    }

    /** Every 100 ms for [ms]: one message of each type, the engine's last, and a tick. */
    private fun run(ms: Long, rpm: Int = 800, kmh: (Long) -> Int = { 0 }) {
        val end = clock + ms
        while (clock < end) {
            for (id in profile.ids) if (id != engineId) frame(id)
            val raw = rpm * 4
            frame(engineId, "0000%02X%02X0000%02X00".format(raw and 0xFF, raw shr 8, kmh(clock)))
            coach.tick()
            clock += 100
        }
    }

    /** No messages for [ms], ticking every 250 ms. */
    private fun silence(ms: Long) {
        val end = clock + ms
        while (clock < end) { clock = minOf(clock + 250, end); coach.tick() }
    }

    @Before fun turnOn() = coach.settings(on = true, level = Level.RARE)

    @Test fun driveStartsWhenEngineTurns() {
        assertFalse(state.driving)
        run(2_000, rpm = 0)
        assertEquals(true, state.known)
        assertFalse(state.driving)
        run(500, rpm = 800)
        assertTrue(state.driving)
    }

    @Test fun stallDoesNotEnd() {
        run(2_000)
        run(10_000, rpm = 0)
        assertTrue(state.driving)
    }

    @Test fun silenceEndsAfterTwoSeconds() {
        run(2_000)
        // the last message came 100 ms before the silence began
        silence(1_900)
        assertTrue(state.driving)
        silence(250)
        assertFalse(state.driving)
    }

    @Test fun replugWithinTwoSecondsSameDrive() {
        run(2 * 60_000L)
        silence(1_900)
        run(2 * 60_000L)
        assertTrue(state.driving)
        assertNull(store.read())
        silence(3_000)
        // one drive of four minutes, not two of two
        assertEquals(4, store.read()!!.minutes)

        // pulled for longer: two drives, each too short for a summary
        run(2 * 60_000L)
        silence(2_500)
        assertFalse(state.driving)
        run(2 * 60_000L)
        silence(3_000)
        assertNull(store.read())
        assertNull(state.summary)
    }

    @Test fun unpluggedEndsAtOnce() {
        run(4 * 60_000L + 1_000)
        coach.unplugged()
        assertFalse(state.driving)
        assertEquals(4, store.read()!!.minutes)
    }

    @Test fun summaryWrittenAndClearedNextDrive() {
        run(5 * 60_000L)
        silence(3_000)
        val s = store.read()
        assertNotNull(s)
        assertEquals(s, state.summary)
        // it ended with the last message
        assertEquals(clock - 3_100, s!!.endedAtMs)
        run(1_000, rpm = 0)
        assertEquals(s, state.summary) // a stopped engine is not yet a drive
        run(500)
        assertNull(store.read())
        assertNull(state.summary)
        assertTrue(state.driving)
    }

    @Test fun summaryKeptAcrossRestarts() {
        run(5 * 60_000L)
        silence(3_000)
        val again = Coach(profile, RuleBook.load(), store, voice, { clock }, { "" })
        assertEquals(store.read(), again.state.value.summary)
    }

    /** Cruise at 50 km/h, brake hard to a stop, and stand: hard braking is said at the standstill. */
    private fun hardStop() {
        run(10_000) { 50 }
        val braking = clock
        run(2_000) { t -> maxOf(0, 50 - ((t - braking) / 100 * 2.5).toInt()) }
        run(6_000) { 0 }
    }

    @Test fun flagPerUtterance() {
        coach.settings(on = true, level = Level.OFTEN)
        hardStop()
        assertEquals(1, voice.said.size)
        assertTrue(voice.said.single() in RuleBook.load().rules.single { it.id == "hard-braking" }.phrases)
        assertEquals(voice.said, state.flags.map { it.label })
        assertEquals(voice.said.single(), state.lastSaid!!.first)
        assertEquals(state.flags.single().tMs, state.lastSaid!!.second)
        assertNull(state.speaking)
    }

    @Test fun silentOrOffSaysNothing() {
        coach.settings(on = true, level = Level.SILENT)
        hardStop()
        coach.settings(on = false, level = Level.OFTEN)
        hardStop()
        assertTrue(voice.said.isEmpty())
        assertTrue(state.flags.isEmpty())
    }

    @Test fun speakingShownUntilTheVoiceIsDone() {
        var finish: ((Boolean) -> Unit)? = null
        val slow = object : CoachVoice {
            override fun say(text: String, done: (ok: Boolean) -> Unit) { finish = done }
            override fun stop() = Unit
        }
        val c = Coach(profile, RuleBook.load(), store, slow, { clock }, { "" })
        val p = SlcanParser(c)
        c.settings(on = true, level = Level.OFTEN)
        fun step(rpm: Int, kmh: Int) {
            for (id in profile.ids) if (id != engineId) { val t = "t%03X80000000000000000\r".format(id); p.feed(t.toByteArray(), t.length) }
            val raw = rpm * 4
            val t = "t%03X8%s\r".format(engineId, "0000%02X%02X0000%02X00".format(raw and 0xFF, raw shr 8, kmh))
            p.feed(t.toByteArray(), t.length)
            clock += 100
        }
        repeat(100) { step(800, 50) }
        val braking = clock
        repeat(20) { step(800, maxOf(0, 50 - ((clock - braking) / 100 * 2.5).toInt())) }
        repeat(60) { step(800, 0) }
        val words = c.state.value.speaking
        assertNotNull(words)
        finish!!(false) // a failed phrase still counts as said
        assertNull(c.state.value.speaking)
        assertEquals(words, c.state.value.lastSaid!!.first)
    }

    @Test fun notInFrontStopsWatching() {
        coach.settings(on = true, level = Level.OFTEN)
        run(2_000)
        assertTrue(state.driving)
        coach.inFront(false)
        assertFalse(state.driving)
        hardStop()
        assertFalse(state.driving)
        assertTrue(voice.said.isEmpty())
        assertTrue(state.flags.isEmpty())
        coach.inFront(true)
        run(500)
        assertTrue(state.driving)
    }
}
