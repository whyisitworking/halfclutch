package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.live.CarState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The live coach on a real drive: when it speaks, when it holds its tongue, and what the screens are told. */
class CoachTest {
    private var clock = 0L
    private val voice = FakeVoice()
    private val coach = Coach(voice) { clock }
    private val state get() = coach.state.value

    /** Ends every phrase at once, or, when not [atOnce], never by itself. */
    private class FakeVoice : CoachVoice {
        var atOnce = true
        val said = mutableListOf<String>()
        var finish: ((Boolean) -> Unit)? = null
        var stops = 0
        var readied = 0
        override fun say(text: String, done: (ok: Boolean) -> Unit) { said += text; if (atOnce) done(true) else finish = done }
        override fun stop() { stops++ }
        override fun ready() { readied++ }
    }

    /** The first [untilMs] of a real drive; [each] is called before every message. */
    private fun drive(untilMs: Long = Long.MAX_VALUE, each: () -> Unit = {}) {
        val car = CarState(CarProfile.verna())
        val messages = object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                if (clock > untilMs) return
                each()
                val m = car.heard(id, data, length, clock)
                coach.heard(clock, car.known, m)
            }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }
        SampleDrive.play(SampleDrive.ids().first(), messages, { t, a, b, c, d, e, f -> if (t <= untilMs) coach.motion(t, a, b, c, d, e, f) }) { if (it <= untilMs || clock <= untilMs) clock = it }
    }

    @Test fun offItSaysNothingButStillKnowsTheDrive() {
        drive()
        assertEquals(emptyList<String>(), voice.said)
        assertEquals(0, voice.readied)
        assertTrue(state.driving); assertEquals(true, state.known); assertNull(state.lastSaid)
    }

    @Test fun onItSpeaksAndShowsItsWords() {
        coach.settings(CoachMode.SPEAKS, focus = null)
        assertTrue("made ready before it is needed", voice.readied > 0)
        drive()
        assertTrue("${voice.said}", voice.said.size > 5)
        assertEquals(voice.said.last(), state.lastSaid!!.remark.text)
    }

    /** Its words are shown for as long as they would have been said, one after the other, and nothing is said (D73). */
    @Test fun silentItShowsItsWordsAndSaysNothing() {
        coach.settings(CoachMode.SILENT, focus = null)
        val shown = mutableListOf<Said>()
        drive { state.lastSaid?.let { if (it != shown.lastOrNull()) shown += it } }
        assertEquals(emptyList<String>(), voice.said)
        assertEquals("nor is the voice made ready", 0, voice.readied)
        assertTrue("$shown", shown.size > 5)
        for (s in shown) assertTrue("from when they came", s.overMs!! - s.atMs - s.remark.saysMs in 0..20)
        for ((a, b) in shown.zipWithNext()) assertTrue("never over one still being read", b.atMs >= a.overMs!!)
    }

    @Test fun silencedItIsCutAndItsWordsStay() {
        voice.atOnce = false
        coach.settings(CoachMode.SPEAKS, focus = null)
        drive()
        coach.settings(CoachMode.SILENT, focus = null)
        assertEquals(1, voice.stops)
        assertEquals("the screen lets go of them soon", clock, state.lastSaid!!.overMs)
    }

    @Test fun aCoachThatWasOnStillSpeaks() {
        assertEquals("stored before it could be silent", CoachMode.SPEAKS, CoachMode.of(on = true, silent = false))
        assertEquals(listOf(CoachMode.SILENT, CoachMode.OFF), listOf(CoachMode.of(on = true, silent = true), CoachMode.of(on = false, silent = false)))
    }

    @Test fun aPressGoesRound() = assertEquals(listOf(CoachMode.SILENT, CoachMode.OFF, CoachMode.SPEAKS), CoachMode.entries.map { it.next() })

    @Test fun workingOnOneThingItSpeaksOnlyOfThat() {
        coach.settings(CoachMode.SPEAKS, focus = "gears")
        drive()
        val words = Reason.entries.filter { it.lesson == "gears" }.flatMap { r -> (0..2).flatMap { turn -> (2..4).map { r.say(turn, it).said } } }
        assertTrue(voice.said.isNotEmpty())
        assertEquals(emptyList<String>(), voice.said.filter { it !in words })
    }

    /** It speaks of a moment that was already under way when it was turned on. */
    @Test fun turnedOnPartWayItHasBeenWatchingAllAlong() {
        val first = remarks().first { it.tMs - it.momentMs > 300 }
        drive { if (clock > first.momentMs + 100 && !state.on) coach.settings(CoachMode.SPEAKS, focus = null) }
        assertEquals(first.text, voice.said.first())
    }

    /** What the coach says of the same drive when it is on from the start. */
    private fun remarks(): List<Remark> {
        val all = mutableListOf<Remark>(); val car = CarState(CarProfile.verna()); var t = 0L
        val watcher = Watcher(Trees.load()) { all += it }
        SampleDrive.play(SampleDrive.ids().first(), object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) { val m = car.heard(id, data, length, t); watcher.heard(t, car.known, m) }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }, watcher::motion) { t = it }
        return all
    }

    @Test fun workingOnSomethingElseItStartsWithoutOldWords() {
        coach.settings(CoachMode.SPEAKS, focus = null)
        drive()
        coach.settings(CoachMode.SPEAKS, focus = null)
        assertTrue("the same settings change nothing", state.lastSaid != null)
        coach.settings(CoachMode.SPEAKS, focus = "gears")
        assertNull(state.lastSaid)
    }

    @Test fun oneRemarkAtATime() {
        voice.atOnce = false
        coach.settings(CoachMode.SPEAKS, focus = null)
        drive()
        assertEquals(1, voice.said.size)
        assertNull("still being said", state.lastSaid!!.overMs)
        clock += 700
        voice.finish!!(true)
        assertEquals("the screen counts from here", clock, state.lastSaid!!.overMs)
    }

    @Test fun turningItOffOrListeningCutsThePhrase() {
        voice.atOnce = false
        coach.settings(CoachMode.SPEAKS, focus = null)
        drive()
        coach.listening(true)
        assertEquals(1, voice.stops)
        assertEquals(clock, state.lastSaid!!.overMs)
        coach.settings(CoachMode.OFF, focus = null)
        assertEquals("nothing left to cut", 1, voice.stops)
    }

    @Test fun itHoldsItsTongueWhileTheDriverSpeaks() {
        coach.settings(CoachMode.SPEAKS, focus = null)
        coach.listening(true)
        drive()
        assertEquals(emptyList<String>(), voice.said)
    }

    @Test fun silenceEndsTheDriveAndTheNextStartsAnew() {
        coach.settings(CoachMode.SPEAKS, focus = null)
        drive()
        clock += 1_000; coach.tick(); assertTrue(state.driving)
        clock += 1_500; coach.tick(); assertFalse(state.driving)
        assertTrue("the last words stay until the next drive", state.lastSaid != null)
        val was = clock
        clock = 0; drive(30_000)
        assertTrue(state.driving); assertTrue(was > 0)
    }

    @Test fun outOfSightItNeitherWatchesNorSpeaks() {
        coach.settings(CoachMode.SPEAKS, focus = null)
        coach.inFront(false)
        drive()
        assertEquals(emptyList<String>(), voice.said)
        assertFalse(state.driving)
    }


    /** Old words must not come back as if they had just been said. */
    @Test fun turnedOnAgainItStartsWithoutOldWords() {
        coach.settings(CoachMode.SPEAKS, focus = null)
        drive()
        coach.settings(CoachMode.OFF, focus = null)
        coach.settings(CoachMode.SPEAKS, focus = null)
        assertNull(state.lastSaid)
    }

    /** The screen's two lines are short, and carry the gears the voice says. */
    @Test fun everyRemarkHasWhatToDoAndWhy() {
        for (r in Reason.entries) for (turn in 0..2) for (g in 2..4) r.say(turn, g).run {
            assertTrue(act, act.endsWith(".") && act.length <= 23)
            assertTrue(why, why.isNotEmpty() && !why.endsWith(".") && why.length <= 33)
            assertFalse("$act $why $said", '{' in act + why + said)
            for (n in Regex("[1-4](st|nd|rd|th)").findAll(act + why)) assertTrue("$act $why / $said", n.value in said || r == Reason.GEAR)
        }
    }
}
