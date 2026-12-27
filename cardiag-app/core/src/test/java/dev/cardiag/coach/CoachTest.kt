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
    private val all = LessonBook.load().lessons.map { it.id }.toSet()
    private val state get() = coach.state.value

    /** Ends every phrase at once, or, when not [atOnce], never by itself. */
    private class FakeVoice : CoachVoice {
        var atOnce = true
        val said = mutableListOf<String>()
        var finish: ((Boolean) -> Unit)? = null
        var stops = 0
        var readied = 0
        override fun say(text: String, chime: Chime?, done: (ok: Boolean) -> Unit) { said += text; if (atOnce) done(true) else finish = done }
        override fun stop() { stops++ }
        override fun ready() { readied++ }
    }

    /** The first [untilMs] of a real drive, on a clock that stands at [from] when it begins; [each] is called before every message. */
    private fun drive(untilMs: Long = Long.MAX_VALUE, from: Long = 0, each: () -> Unit = {}) {
        val car = CarState(CarProfile.verna())
        val messages = object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                if (clock - from > untilMs) return
                each()
                val m = car.heard(id, data, length, clock)
                coach.heard(clock, car.known, m)
            }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }
        SampleDrive.play(SampleDrive.ids().first(), messages, { t, a, b, c, d, e, f -> if (t <= untilMs) coach.motion(from + t, a, b, c, d, e, f) }) { if (it <= untilMs || clock - from <= untilMs) clock = from + it }
    }

    /** Nobody should drive for the dots, so they are not shown either while it only takes notes (D76). */
    @Test fun passiveItSaysNothingButStillKnowsTheDrive() {
        coach.settings(CoachMode.PASSIVE, all)
        drive { assertEquals(emptyList<Dot>(), coach.dots) }
        assertEquals(emptyList<String>(), voice.said)
        assertEquals(0, voice.readied)
        assertTrue(state.driving); assertEquals(true, state.known); assertNull(state.lastSaid)
    }

    @Test fun everythingDoneHasADot() {
        coach.settings(CoachMode.FEEDBACK, all)
        val seen = HashMap<Long, Dot>()
        drive { coach.dots.forEach { seen[it.tMs] = it } }
        assertTrue("${seen.size}", seen.size > 3 * voice.said.size / 2)
        assertTrue("only the last while is kept", coach.dots.all { clock - it.tMs < 200_000 })
        for (v in listOf(Verdict.BAD, Verdict.FINE, Verdict.GOOD)) assertTrue("$v", seen.values.any { it.verdict == v })
    }

    @Test fun onItSpeaksAndShowsItsWords() {
        coach.settings(CoachMode.FEEDBACK, all)
        assertTrue("made ready before it is needed", voice.readied > 0)
        drive()
        assertTrue("${voice.said}", voice.said.size > 5)
        assertEquals(voice.said.last(), state.lastSaid!!.remark.text)
    }

    /** It speaks only of a mistake that comes back, and once it is put right (D76). */
    @Test fun polishItSpeaksOnlyOfWhatComesBack() {
        coach.settings(CoachMode.POLISH, all)
        val told = mutableListOf<Remark>()
        drive { state.lastSaid?.remark?.let { if (it != told.lastOrNull()) told += it } }
        assertTrue("$told", told.isNotEmpty() && told.all { it.again })
        val polish = voice.said.size
        voice.said.clear(); clock += 5_000; coach.tick(); clock = 0
        coach.settings(CoachMode.FEEDBACK, all); drive()
        assertTrue("$polish of ${voice.said.size}", polish < voice.said.size)
    }

    @Test fun madePassiveItIsCut() {
        voice.atOnce = false
        coach.settings(CoachMode.FEEDBACK, all)
        drive()
        coach.settings(CoachMode.PASSIVE, all)
        assertEquals(1, voice.stops)
        assertEquals("the screen lets go of them soon", clock, state.lastSaid!!.overMs)
    }

    @Test fun aCoachThatWasOnStillSpeaks() {
        assertEquals("stored before the three modes", CoachMode.FEEDBACK, CoachMode.of(null, on = true, silent = false))
        assertEquals("silent or off", listOf(CoachMode.PASSIVE, CoachMode.PASSIVE), listOf(CoachMode.of(null, on = true, silent = true), CoachMode.of(null, on = false, silent = false)))
        assertEquals("the first time", CoachMode.FEEDBACK, CoachMode.of(null, on = null, silent = false))
        for (m in CoachMode.entries) assertEquals(m, CoachMode.of(m.name, on = false, silent = true))
    }

    @Test fun aPressGoesRound() = assertEquals(listOf(CoachMode.POLISH, CoachMode.PASSIVE, CoachMode.FEEDBACK), CoachMode.entries.map { it.next() })

    @Test fun workingOnOneThingItSpeaksOnlyOfThat() {
        coach.settings(CoachMode.FEEDBACK, setOf("gears"))
        drive()
        val gears = Reason.entries.filter { it.lesson == "gears" }
        val words = gears.flatMap { r -> (2..4).flatMap { g -> (0..2).map { turn -> r.say(turn, g).said } + Reason.stillIn(g).said + if (r.canBeRight) (0..2).map { r.putRight(it, g).said } else emptyList() } }
        assertTrue(voice.said.isNotEmpty())
        assertEquals(emptyList<String>(), voice.said.filter { it !in words })
    }

    @Test fun workingOnNothingItSaysNothing() {
        coach.settings(CoachMode.FEEDBACK, emptySet())
        drive()
        assertEquals(emptyList<String>(), voice.said)
    }

    /** It speaks of a moment that was already under way when it was turned on. */
    @Test fun turnedOnPartWayItHasBeenWatchingAllAlong() {
        val first = remarks().first { it.tMs - it.momentMs > 300 && it.reason != Reason.GEAR }
        coach.settings(CoachMode.PASSIVE, all)
        drive { if (clock > first.momentMs + 100 && !state.talks) coach.settings(CoachMode.FEEDBACK, all) }
        assertTrue("${first.text}: ${voice.said.take(3)}", first.text in voice.said.take(2))
    }

    /** What the coach says of the same drive when it is on from the start. */
    private fun remarks(): List<Remark> {
        val all = mutableListOf<Remark>(); val car = CarState(CarProfile.verna()); var t = 0L
        val watcher = Watcher(Trees.load()) { all.add(it) }
        SampleDrive.play(SampleDrive.ids().first(), object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) { val m = car.heard(id, data, length, t); watcher.heard(t, car.known, m) }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }, watcher::motion) { t = it }
        return all
    }

    @Test fun workingOnSomethingElseItStartsWithoutOldWords() {
        coach.settings(CoachMode.FEEDBACK, all)
        drive()
        coach.settings(CoachMode.FEEDBACK, all)
        assertTrue("the same settings change nothing", state.lastSaid != null)
        coach.settings(CoachMode.FEEDBACK, setOf("gears"))
        assertNull(state.lastSaid)
    }

    @Test fun oneRemarkAtATime() {
        voice.atOnce = false
        coach.settings(CoachMode.FEEDBACK, all)
        drive()
        assertEquals(1, voice.said.size)
        assertNull("still being said", state.lastSaid!!.overMs)
        clock += 700
        voice.finish!!(true)
        assertEquals("the screen counts from here", clock, state.lastSaid!!.overMs)
    }

    @Test fun turningItOffOrListeningCutsThePhrase() {
        voice.atOnce = false
        coach.settings(CoachMode.FEEDBACK, all)
        drive()
        coach.listening(true)
        assertEquals(1, voice.stops)
        assertEquals(clock, state.lastSaid!!.overMs)
        coach.settings(CoachMode.PASSIVE, all)
        assertEquals("nothing left to cut", 1, voice.stops)
    }

    @Test fun itHoldsItsTongueWhileTheDriverSpeaks() {
        coach.settings(CoachMode.FEEDBACK, all)
        coach.listening(true)
        drive()
        assertEquals(emptyList<String>(), voice.said)
    }

    @Test fun silenceEndsTheDriveAndTheNextStartsAnew() {
        coach.settings(CoachMode.FEEDBACK, all)
        drive()
        clock += 1_000; coach.tick(); assertTrue(state.driving)
        clock += 1_500; coach.tick(); assertFalse(state.driving)
        assertTrue("the last words stay until the next drive", state.lastSaid != null)
        drive(30_000, from = clock + 60_000)
        assertTrue(state.driving)
        assertTrue("another drive's dots", coach.dots.all { clock - it.tMs <= 30_000 })
    }

    /** A cable that shook loose for a moment does not make the coach forget what it said: it is the same drive for the recorder too. */
    @Test fun aShortSilenceIsTheSameDrive() {
        fun polishedAfter(silenceMs: Long): Int {
            val voice = FakeVoice()
            clock = 0
            val coach = Coach(voice) { clock }
            coach.settings(CoachMode.POLISH, all)
            val car = CarState(CarProfile.verna())
            fun half(from: Long) = SampleDrive.play(SampleDrive.ids().first(), object : BoardListener {
                override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) { if (clock - from <= 240_000) coach.heard(clock, car.known, car.heard(id, data, length, clock)) }
                override fun onReply(text: String) = Unit
                override fun onRefused() = Unit
                override fun onDamaged() = Unit
            }, { t, a, b, c, d, e, f -> if (t <= 240_000) coach.motion(from + t, a, b, c, d, e, f) }) { if (it <= 240_000) clock = from + it else clock = maxOf(clock, from + 240_001) }
            half(0)
            val end = clock
            val dots = coach.dots.size
            assertTrue("$dots", dots > 0)
            val before = voice.said.size
            clock += silenceMs; coach.tick(); assertFalse(coach.state.value.driving)
            half(clock)
            assertTrue(clock > end)
            return voice.said.size - before
        }
        val same = polishedAfter(3_000)
        val another = polishedAfter(61_000)
        assertTrue("$same after a moment, $another after a minute", same > another)
    }

    /** Turned on half way, it says why from then on; the next drive starts anew (D80). */
    @Test fun itSaysWhyOnlyWhenAsked() {
        fun whys() = voice.said.count { s -> Reason.entries.any { r -> r.because?.let(s::endsWith) == true } }
        fun another() { clock += 3_000; coach.tick(); drive(from = clock + 120_000) }
        coach.settings(CoachMode.FEEDBACK, all)
        drive()
        assertEquals("off at first", 0, whys())
        coach.settings(CoachMode.FEEDBACK, all, whys = true)
        assertTrue(state.whys)
        another()
        val first = whys()
        assertTrue("$first", first > 0)
        another()
        assertEquals("again on another drive", 2 * first, whys())
    }

    /** Polish speaks of a mistake only when it comes back, so that is when it says why. */
    @Test fun polishSaysWhyWithTheFirstItSpeaksOf() {
        coach.settings(CoachMode.POLISH, all, whys = true)
        drive()
        val mistakes = voice.said.filter { s -> Reason.entries.any { r -> r.because?.let(s::endsWith) == true } }
        assertEquals("each once: ${voice.said}", mistakes.toSet().size, mistakes.size)
        assertTrue("${voice.said}", mistakes.isNotEmpty())
    }

    /** Polishing or not, after an emergency stop it asks, the first time too. */
    @Test fun anEmergencyStopIsNoHabit() {
        val polish = CoachState(CoachMode.POLISH, all)
        fun remark(r: Reason, again: Boolean) = Remark(0, 0, r, "x", again = again)
        assertEquals(listOf(true, false, true, false), listOf(remark(Reason.HARDSTOP, false), remark(Reason.GEAR, false), remark(Reason.GEAR, true), remark(Reason.LOWER, false)).map(polish::tells))
    }

    @Test fun outOfSightItNeitherWatchesNorSpeaks() {
        coach.settings(CoachMode.FEEDBACK, all)
        coach.inFront(false)
        drive()
        assertEquals(emptyList<String>(), voice.said)
        assertFalse(state.driving)
    }


    /** Old words must not come back as if they had just been said. */
    @Test fun turnedOnAgainItStartsWithoutOldWords() {
        coach.settings(CoachMode.FEEDBACK, all)
        drive()
        coach.settings(CoachMode.PASSIVE, all)
        coach.settings(CoachMode.FEEDBACK, all)
        assertNull(state.lastSaid)
    }

    /** The screen's two lines are short, and carry the gears the voice says as words. */
    @Test fun everyRemarkHasWhatToDoAndWhy() {
        val gears = mapOf("1st" to "first", "2nd" to "second", "3rd" to "third", "4th" to "fourth")
        for (r in Reason.entries) for (g in 2..4) for (l in (0..2).map { r.say(it, g) } + if (r.canBeRight) (0..2).map { r.putRight(it, g) } else emptyList()) l.run {
            assertTrue(act, act.last() in ".?" && act.length <= 23)
            assertTrue(why, why.isNotEmpty() && !why.endsWith(".") && why.length <= 33)
            assertFalse("$act $why $said", '{' in act + why + said)
            assertFalse("read as a word, not a number: $said", said.any(Char::isDigit))
            for (n in Regex("[1-4](st|nd|rd|th)").findAll(act + why)) if (!r.cue) assertTrue("$act $why / $said", gears.getValue(n.value) in said.lowercase())
        }
        assertEquals("Third is too high here. Take second.", Reason.GEAR.say(0, 3).said)
        assertEquals(listOf("Take second.", "Third now.", "Still in third. Take second."), listOf(Reason.LOWER.say(0, 3), Reason.HIGHER.say(0, 3), Reason.stillIn(3)).map { it.said })
    }

    /** Short enough to be heard before the next thing happens (D77). */
    @Test fun itIsBrief() {
        for (r in Reason.entries) for (l in (0..2).map { r.say(it, 3) } + if (r.canBeRight) (0..2).map { r.putRight(it, 3) } else emptyList()) assertTrue(l.said, l.said.split(' ').size <= 10)
    }

    @Test fun aMistakeAgainIsExplainedAnotherWay() {
        for (r in Reason.entries.filter { it.mistake }) assertEquals(3, (0..2).map { r.say(it, 3).said }.toSet().size)
    }
}
