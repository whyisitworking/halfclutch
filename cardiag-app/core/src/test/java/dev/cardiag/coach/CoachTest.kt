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

    /** Finishes every phrase at once, or, when not [atOnce], when [finish] is called. */
    private class FakeVoice : CoachVoice {
        var atOnce = true
        val said = mutableListOf<String>()
        var finish: ((Boolean) -> Unit)? = null
        var stops = 0
        override fun say(text: String, done: (ok: Boolean) -> Unit) { said += text; if (atOnce) done(true) else finish = done }
        override fun stop() { stops++ }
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
        assertTrue("phrases end with a full stop", voice.said.single().endsWith("."))
        assertEquals("the flag drops it, as drawn", voice.said.map { it.removeSuffix(".") }, state.flags.map { it.label })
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

    @Test fun offStillReportsTheCar() {
        coach.settings(on = false, level = Level.RARE)
        run(2_000)
        assertEquals(true, state.known)
        assertFalse(state.driving)
        // and turning it on mid-drive starts reading again
        coach.settings(on = true, level = Level.RARE)
        run(1_000)
        assertTrue(state.driving)
    }

    @Test fun speakingShownUntilTheVoiceIsDone() {
        voice.atOnce = false
        coach.settings(on = true, level = Level.OFTEN)
        hardStop()
        val words = state.speaking
        assertNotNull(words)
        voice.finish!!(false) // a failed phrase still counts as said
        assertNull(state.speaking)
        assertEquals(words, state.lastSaid!!.first)
    }

    @Test fun silentMidPhraseFreesTheSpeaker() {
        voice.atOnce = false
        coach.settings(on = true, level = Level.OFTEN)
        hardStop()
        assertEquals(1, voice.said.size)
        val late = voice.finish!!
        coach.settings(on = true, level = Level.SILENT)
        assertEquals(1, voice.stops)
        assertNull(state.speaking)
        coach.settings(on = true, level = Level.OFTEN)
        // the stopped phrase was not said, so it comes again at once, not after 30 s
        run(1_000)
        assertEquals(2, voice.said.size)
        late(false) // the first phrase's late answer changes nothing
        assertEquals(voice.said[1], state.speaking)
    }

    @Test fun listeningCutsThePhrase() {
        voice.atOnce = false
        coach.settings(on = true, level = Level.OFTEN)
        hardStop()
        assertNotNull(state.speaking)
        coach.listening(true)
        assertEquals(1, voice.stops)
        assertNull(state.speaking)
        coach.listening(false)
        assertEquals(1, voice.stops)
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
