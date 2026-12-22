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
import java.io.File

class CoachTest {
    @get:Rule val folder = TemporaryFolder()
    private val profile = CarProfile.verna()
    private var clock = 0L
    private val store by lazy { SummaryStore(folder.root.resolve("coach-summary.json")) }
    private val lastDrive by lazy { LastDriveStore(folder.root.resolve("last-drive.json")) }
    private val voice = FakeVoice()
    /** True while a message is being handled, as on the board's thread. */
    private var onBoard = false
    /** The lessons' file, which may not be touched while a message is handled. */
    private val lessonFile by lazy {
        object : File(folder.root, "lessons.json") {
            override fun exists(): Boolean {
                check(!onBoard) { "the lessons' file was used on the board's thread" }
                return super.exists()
            }
        }
    }
    private val lessonStore by lazy { LessonStore(lessonFile) }
    private val coach by lazy { coach() }
    /** The car as the recorder hears it, fed every message, telling the coach. */
    private val parser by lazy { SlcanParser(CarFeed(profile, coach) { clock }) }
    private val engineId = profile.engineSpeed!!.id
    private val pedalId = profile.pedal!!.id

    private fun coach() = Coach(profile, RuleBook.load(), LessonBook.load(), store, lessonStore, lastDrive, voice, { clock }, { "at$it" }, { 1_000_000 + clock })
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
        onBoard = true
        try { parser.feed(text.toByteArray(), text.length) } finally { onBoard = false }
    }

    private var clutchDown: (Long) -> Boolean = { false }

    /** Every 100 ms for [ms]: one message of each type, the engine's last, and a tick. [pedal] is the raw accelerator byte. With no [rpm] the engine idles, or turns as in gear. */
    private fun run(ms: Long, rpm: Int? = null, pedal: (Long) -> Int = { 0 }, kmh: (Long) -> Int = { 0 }) {
        val end = clock + ms
        while (clock < end) {
            for (id in profile.ids) when (id) {
                engineId -> Unit
                pedalId -> frame(id, "000000%s0000%02X00".format(if (clutchDown(clock)) "80" else "00", pedal(clock)))
                else -> frame(id)
            }
            val raw = (rpm ?: maxOf(800, kmh(clock) * 32)) * 4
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

    /** Pulling the cable is silence: the drive ends on it, with its length up to the last message. */
    @Test fun unpluggedEndsOnSilence() {
        run(4 * 60_000L + 1_000)
        silence(2_250)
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
        val again = coach()
        assertEquals(store.read(), again.state.value.summary)
    }

    /** Cruise at 50 km/h, brake hard to a stop, and stand: it is said at the standstill. */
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
        // a stop from 50 km/h in two seconds is braked hard, and jerky at the end
        assertTrue(voice.said.toString(), voice.said.single() in RuleBook.load().rules.filter { it.id == "hard-braking" || it.id == "jerky-stop" }.flatMap { it.phrases })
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

    @Test fun leavingTheFrontCutsThePhrase() {
        voice.atOnce = false
        coach.settings(on = true, level = Level.OFTEN)
        hardStop()
        assertNotNull(state.speaking)
        coach.inFront(false)
        assertEquals(1, voice.stops)
        assertNull(state.speaking)
        assertFalse(state.driving)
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

    /** The car is heard all along, so back in front the coach knows it at once (Q5), and the engine's first turn starts a drive. */
    @Test fun backInFrontKnowsTheCarAtOnce() {
        run(2_000, rpm = 0)
        coach.inFront(false)
        run(5_000, rpm = 0)
        coach.inFront(true)
        clock += 100
        frame(engineId, "0000200C00000000")
        assertEquals(true, state.known)
        assertTrue(state.driving)
    }

    /** Six hard stops and two more minutes standing: enough to count as practice of brake control. */
    private fun brakePractice() {
        repeat(6) { hardStop() }
        run(2 * 60_000L)
        silence(3_000)
    }

    /** A lesson speaks once the car is moving steadily again, so a hard stop and a steady 50 km/h. */
    private fun hardStopThenCruise() {
        hardStop()
        run(6_000) { 50 }
    }

    @Test fun lessonTurnsTheCoachOnForOneDrive() {
        coach.settings(on = false, level = Level.OFTEN)
        coach.lesson("brakes")
        assertEquals("Brake control", state.lesson)
        assertEquals("brakes", state.lessonId)
        hardStopThenCruise()
        assertEquals(1, voice.said.size)
        assertTrue(voice.said.single() in RuleBook.load().rules.single { it.id == "hard-braking" }.phrases)
        silence(3_000)
        assertNull(state.lesson)
        assertNull(state.lessonId)
        // the next drive is back to the coach being off
        hardStopThenCruise()
        assertEquals(1, voice.said.size)
        assertFalse(state.driving)
    }

    /** At 50 km/h, the accelerator stamped down and let go every two seconds, then a steady cruise. */
    private fun jabs() {
        run(10_000, pedal = { t -> if (t / 2_000 % 2 == 0L) 0 else 200 }) { 50 }
        run(6_000) { 50 }
    }

    @Test fun lessonRulesOnlyRunInALesson() {
        coach.settings(on = true, level = Level.OFTEN)
        jabs()
        silence(LONG_BREAK)
        val jab = RuleBook.load().rules.single { it.id == "pedal-jab" }.phrases
        val lift = RuleBook.load().rules.single { it.id == "sudden-lift" }.phrases
        // the sudden lifts between the jabs are said on any drive, the jabs only in the lesson
        assertTrue(voice.said.toString(), voice.said.isNotEmpty() && voice.said.all { it in lift })
        assertFalse(detectors().any { (it as Detector).rule.lessonOnly })

        coach.lesson("throttle")
        val before = voice.said.size
        jabs()
        val said = voice.said.drop(before)
        assertTrue(said.toString(), said.isNotEmpty() && said.all { it in jab + lift })
        assertTrue(detectors().any { (it as Detector).rule.id == "pedal-jab" })
    }

    @Test fun endOfLessonDriveGivesAReviewAndKeepsARecord() {
        coach.lesson("brakes")
        brakePractice()
        val r = state.review!!
        assertEquals("brakes", r.lessonId)
        assertEquals(r, lessonStore.review())
        val kept = lessonStore.last("brakes")!!
        // it ended at the tick that saw over two seconds of silence, a second before the last
        assertEquals(1_000_000 + clock - 1_000, kept.endedAtWallMs)
        assertEquals(state.summary!!.description, r.description)
        assertNull(state.lesson)
    }

    @Test fun shortLessonDriveKeepsNoRecord() {
        coach.lesson("brakes")
        hardStop()
        silence(3_000)
        val r = state.review!!
        assertEquals("0 minutes, town and open road", r.description)
        assertEquals(r, lessonStore.review())
        assertNull(lessonStore.last("brakes"))
    }

    @Test fun nextDriveClearsTheReview() {
        coach.lesson("brakes")
        brakePractice()
        assertNotNull(state.review)
        assertEquals(state.review, coach().state.value.review) // kept across restarts
        run(500)
        assertNull(state.review)
        assertNull(lessonStore.review())
        assertNotNull(lessonStore.last("brakes"))
    }

    @Test fun storageNeverOnTheBoardThread() {
        // every message goes through frame(), where the lessons' file throws
        coach.lesson("brakes")
        brakePractice()
        run(500)
        assertNotNull(lessonStore.last("brakes"))
    }

    /** The coach's detectors for the drive under way, read from its private field. */
    private fun detectors(): List<*> = Coach::class.java.getDeclaredField("detectors").apply { isAccessible = true }.get(coach) as List<*>

    @Test fun detectorsRebuiltOnlyWhenTheRulesChange() {
        run(1_000)
        val plain = detectors()
        silence(3_000)
        run(1_000)
        // two plain drives: the same detectors, reset at the start
        assertTrue(plain === detectors())
        silence(3_000)
        coach.lesson("throttle")
        run(1_000)
        // its lesson-only rules make a new set
        assertFalse(plain === detectors())
        assertTrue(detectors().any { (it as Detector).rule.id == "pedal-jab" })
    }

    @Test fun lessonChosenAgainMidDriveComparesWithThisPractice() {
        coach.lesson("brakes")
        repeat(6) { hardStop() }
        run(2 * 60_000L)
        coach.lesson("brakes") // chosen again before this practice is kept
        silence(3_000)
        val first = state.review!!
        assertNotNull(lessonStore.last("brakes"))
        assertEquals("Brake control", state.lesson)
        brakePractice()
        assertEquals(first.rows.map { it.thisDrive }, state.review!!.rows.map { it.lastTime })
    }

    /** The speaker button mutes a lesson too; it still watches, and its review still comes. */
    @Test fun silentSilencesALessonThatStillGivesItsReview() {
        for (on in listOf(true, false)) {
            coach.settings(on, Level.SILENT)
            coach.lesson("brakes")
            brakePractice()
            assertTrue(voice.said.isEmpty())
            assertEquals("brakes", state.review!!.lessonId)
            assertTrue(state.review!!.rows.first().thisDrive.startsWith("6 of"))
        }
        assertNotNull(lessonStore.last("brakes"))
    }

    @Test fun mutingALessonCutsItsPhraseAndUnmutingBringsNothingStale() {
        voice.atOnce = false
        coach.settings(on = false, level = Level.OFTEN)
        coach.lesson("brakes")
        hardStopThenCruise()
        assertNotNull(state.speaking)
        coach.settings(on = false, level = Level.SILENT)
        assertEquals(1, voice.stops)
        assertNull(state.speaking)
        run(40_000) { 50 }
        coach.settings(on = false, level = Level.OFTEN)
        run(40_000) { 50 }
        assertEquals("nothing from before the mute", 1, voice.said.size)
        hardStopThenCruise()
        assertEquals("and the lesson speaks on", 2, voice.said.size)
    }

    @Test fun unmutingTheCoachBringsNothingStale() {
        coach.settings(on = true, level = Level.SILENT)
        hardStop()
        run(60_000) { 50 }
        coach.settings(on = true, level = Level.OFTEN)
        run(10_000) { 50 }
        val old = phrases("hard-braking") + phrases("jerky-stop")
        assertTrue(voice.said.toString(), voice.said.none { it in old })
    }

    /** [n] presses of the clutch at 50 km/h, ten seconds apart, each held for [heldMs]. */
    private fun presses(n: Int, heldMs: Long) {
        val from = clock
        clutchDown = { t -> (t - from) % 10_000 in 1_000 until 1_000 + heldMs }
        run(n * 10_000L, rpm = 2_000) { 50 }
        clutchDown = { false }
    }

    /** The last drive's tallies are kept when it ends, read again at the next start of the app, and beaten once. */
    @Test fun aHabitBetterThanTheLastDriveIsPraisedOnce() {
        coach.settings(on = true, level = Level.OFTEN)
        presses(20, heldMs = 5_000)
        assertEquals(emptyMap<String, Tally>(), lastDrive.read())
        silence(LONG_BREAK)
        assertEquals(Tally(20, 20), lastDrive.read()["riding-clutch"])

        presses(60, heldMs = 1_000)
        val better = voice.said.filter { "clutch work" in it }
        assertEquals(voice.said.toString(), 1, better.size)
        silence(LONG_BREAK)
        assertEquals(Tally(60, 0), lastDrive.read()["riding-clutch"])
        // a drive too short to go by leaves them alone
        presses(2, heldMs = 5_000)
        silence(LONG_BREAK)
        assertEquals(Tally(60, 0), lastDrive.read()["riding-clutch"])
    }

    @Test fun plainDrivesLeaveTheLessonsFileAlone() {
        run(5 * 60_000L)
        silence(3_000)
        run(500)
        assertFalse(lessonFile.exists())
    }

    @Test fun stopTheLessonEndsALessonDriveWithTheCoachOff() {
        coach.settings(on = false, level = Level.OFTEN)
        coach.lesson("brakes")
        brakePractice()
        val kept = lessonStore.last("brakes")!!
        coach.lesson("brakes")
        hardStopThenCruise()
        assertTrue(state.practising)
        val said = voice.said.size
        coach.stopLesson()
        assertFalse(state.driving)
        assertNull(state.lesson)
        assertFalse(state.practising)
        hardStopThenCruise()
        silence(3_000)
        assertEquals(said, voice.said.size)
        assertNull(state.review)
        assertEquals(kept, lessonStore.last("brakes"))
    }

    @Test fun stopTheLessonWithTheCoachOnLeavesAPlainDrive() {
        coach.settings(on = true, level = Level.OFTEN)
        coach.lesson("throttle")
        jabs()
        assertTrue(voice.said.isNotEmpty())
        coach.stopLesson()
        assertTrue(state.driving)
        val said = voice.said.size
        // its lesson-only rules are not spoken once the lesson is let go of, even a minute after the last phrase
        run(60_000) { 50 }
        jabs()
        val jab = RuleBook.load().rules.single { it.id == "pedal-jab" }.phrases
        assertTrue(voice.said.drop(said).none { it in jab })
        silence(3_000)
        assertNull(state.review)
        assertNull(lessonStore.last("throttle"))
    }

    @Test fun stopTheLessonBeforeTheDriveLetsGoOfIt() {
        coach.lesson("brakes")
        assertFalse(state.practising)
        coach.stopLesson()
        assertNull(state.lessonId)
        brakePractice()
        assertNull(state.review)
    }

    @Test fun lessonShownIsTheOnePractised() {
        coach.lesson("brakes")
        run(1_000)
        coach.lesson("throttle")
        assertEquals("Brake control", state.lesson)
        silence(3_000)
        assertEquals("Throttle control", state.lesson)
    }

    /**
     * The detectors feed the speaker in their real order: a chance is counted clean only when it closes clean. One gentle
     * press (two clean chances: the press and its lift), then a jab, must not fade the lesson: the jab is said on the
     * lesson's schedule, a minute after the praise, not five.
     */
    @Test fun aJabAfterCleanPressesIsSaidOnTheLessonsSchedule() {
        coach.lesson("throttle")
        val rpm = 2_000 // over straining's chance bar, so only the pedal's rules have chances
        run(5_000, rpm) { 50 }
        // a gentle press to about 23 %, held, and a gentle lift: clean for both pedal rules
        val from = clock
        run(9_000, rpm, pedal = { t -> val s = t - from; if (s < 2_000) (60 * s / 2_000).toInt() else if (s < 5_000) 60 else (60 - 60 * (s - 5_000) / 2_000).toInt().coerceAtLeast(0) }) { 50 }
        run(6_000, rpm) { 50 }
        val praise = RuleBook.load().rules.single { it.id == "pedal-jab" }.praise
        assertEquals(voice.said.toString(), 1, voice.said.count { it in praise })
        val praisedAt = state.lastSaid!!.second
        // 40 s after the praise: a jab to 78 % in 0.2 s (its chance opens on the press, its finding comes a step later), then a gentle lift over 3 s
        run(praisedAt + 40_000 - clock, rpm) { 50 }
        val jab = clock
        run(4_000, rpm, pedal = { t -> val s = t - jab; if (s < 100) 40 else if (s < 1_000) 200 else (200 - 200 * (s - 1_000) / 3_000).toInt().coerceAtLeast(0) }) { 50 }
        run(30_000, rpm) { 50 }
        val phrases = RuleBook.load().rules.single { it.id == "pedal-jab" }.phrases
        assertTrue(voice.said.toString(), voice.said.any { it in phrases })
        assertTrue(state.lastSaid!!.second - praisedAt in 60_000..70_000)
    }

    private fun phrases(id: String) = RuleBook.load().rules.single { it.id == id }.phrases

    /** The ways a drive breaks off for a moment, each ending the coach's drive. */
    private val breaks = listOf<() -> Unit>(
        { silence(3_000) },
        { coach.inFront(false); silence(1_000); coach.inFront(true) },
        { silence(9 * 60_000L) },
    )

    /** The clutch ridden at 50 km/h twice a minute for [minutes]. */
    private fun ride(minutes: Int) = presses(minutes * 6, heldMs = 5_000)

    /** A moment without the cable or the app must not let the coach say everything again. */
    @Test fun aShortBreakKeepsTheGapTheWaitAndTheCaps() {
        for (pause in breaks) {
            silence(LONG_BREAK)
            coach.settings(on = true, level = Level.OFTEN)
            val from = voice.said.size
            val at = mutableListOf<Long>()
            repeat(20) {
                val before = voice.said.size
                ride(1)
                if (voice.said.drop(before).any { it in phrases("riding-clutch") }) at += state.lastSaid!!.second
                pause()
                assertFalse(state.driving)
            }
            assertEquals("said ${voice.said.drop(from)} at $at", 3, voice.said.drop(from).count { it in phrases("riding-clutch") })
            assertTrue("$at", at.zipWithNext().all { (a, b) -> b - a >= 4 * 60_000L })
        }
    }

    @Test fun aLongBreakStartsAfresh() {
        coach.settings(on = true, level = Level.OFTEN)
        ride(1)
        silence(LONG_BREAK)
        ride(1)
        assertEquals(2, voice.said.count { it in phrases("riding-clutch") })
    }

    /** Coolant reads as cold here. Idling before driving off is worth a word; a wait after a break in the drive is not. */
    @Test fun aShortBreakRemembersThatTheCarHasMoved() {
        coach.settings(on = true, level = Level.OFTEN)
        run(40_000)
        assertEquals(1, voice.said.count { it in phrases("cold-idle") })
        silence(LONG_BREAK)
        run(10_000) { 50 }
        for (pause in breaks) {
            pause()
            run(50_000)
        }
        // a lesson's own rules make new detectors, which must know it too
        silence(3_000)
        coach.lesson("throttle")
        run(50_000)
        coach.stopLesson()
        assertEquals(1, voice.said.count { it in phrases("cold-idle") })
    }

    /** One trip in two halves is kept whole, and compared with the trip before, not with its own first half. */
    @Test fun aShortBreakDoesNotSplitTheTripKept() {
        coach.settings(on = true, level = Level.OFTEN)
        presses(20, heldMs = 5_000)
        silence(LONG_BREAK)
        presses(20, heldMs = 1_000)
        silence(3_000)
        assertEquals(Tally(20, 0), lastDrive.read()["riding-clutch"])
        presses(3, heldMs = 5_000)
        silence(3_000)
        assertEquals("the whole trip, though its second half was short", Tally(23, 3), lastDrive.read()["riding-clutch"])
        presses(30, heldMs = 1_000)
        assertEquals("said once in the whole trip", 1, voice.said.count { "clutch work" in it })
        silence(3_000)
        assertEquals(Tally(53, 3), lastDrive.read()["riding-clutch"])
    }

    /** The summary is still of each part, as before: a short break shows one, and going on clears it. */
    @Test fun aShortBreakStillEndsTheSummary() {
        run(4 * 60_000L + 1_000)
        silence(3_000)
        assertEquals(4, state.summary!!.minutes)
        run(5 * 60_000L + 1_000)
        assertNull(state.summary)
        silence(3_000)
        assertEquals(5, state.summary!!.minutes)
    }

    /** As on a climb: the car loses speed though the accelerator is half way down. */
    private fun climb() {
        run(6_000, pedal = { 128 }) { 60 }
        val from = clock
        run(4_000, pedal = { 128 }) { t -> 60 - ((t - from) / 400).toInt() }
        run(6_000, pedal = { 128 }) { 50 }
    }

    @Test fun onlyTheLessonSpeaksOfSlowingOnAHeavyAccelerator() {
        fun said() = voice.said.count { it in phrases("slowing-on-power") }
        coach.settings(on = true, level = Level.OFTEN)
        climb()
        assertEquals(0, said())
        silence(LONG_BREAK)
        coach.lesson("fuel")
        climb()
        assertEquals("as the lesson always has", 1, said())
        coach.stopLesson()
        run(60_000) { 50 }
        climb()
        assertEquals("the lesson let go of, the coach's own limits are back", 1, said())
    }

    /** A voice that never answers does not leave its words on the screen. */
    @Test fun aStuckPhraseLeavesTheScreen() {
        voice.atOnce = false
        coach.settings(on = true, level = Level.OFTEN)
        hardStop()
        assertNotNull(state.speaking)
        run(31_000)
        assertNull(state.speaking)
        assertEquals(1, voice.said.size)
    }

    private companion object {
        /** Longer than what still counts as one trip. */
        const val LONG_BREAK = 11 * 60_000L
    }
}
