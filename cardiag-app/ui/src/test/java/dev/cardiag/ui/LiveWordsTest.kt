package dev.cardiag.ui

import dev.cardiag.check.CheckState
import dev.cardiag.check.EngineCheck
import dev.cardiag.check.Problem
import dev.cardiag.check.Sureness
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.DriveCoach
import dev.cardiag.coach.LessonReview
import dev.cardiag.coach.Level
import dev.cardiag.drive.DriveInfo
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.recording.Link
import dev.cardiag.recording.PastDrive
import dev.cardiag.recording.RecorderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one sentence of the live screen: what it says, and what wins when several things could be said. */
class LiveWordsTest {
    private val now = 100_000L
    private val running = LiveSnapshot(true, 1073, 17, 0, 780f, 0f, .12f, 88f)
    private val off = running.copy(engine = 0f)
    private val stranger = LiveSnapshot(false, 1073, 40, 0, null, null, null, null)
    private val unclear = stranger.copy(known = null)

    private val plugged = RecorderState(Link.LISTENING)
    private val drive = plugged.copy(recording = true, sinceMs = 0)
    private val cableOut = drive.copy(link = Link.NONE, paused = true)

    private val quietCoach = CoachState(known = true)
    private val on = CoachState(on = true, level = Level.OFTEN, known = true)
    private val said = on.copy(driving = true, lastSaid = "Next long stop, try neutral." to now - 1_000)
    private val item = CoachSummary.Item("a", "No straining", "x")
    private fun summary(well: Int, improve: Int) = CoachSummary(0, 40, "40 minutes", List(well) { item }, List(improve) { item })
    private val done = on.copy(summary = summary(2, 1))
    private val review = LessonReview("throttle", "Throttle control", "32 minutes", emptyList(), "About the same.", "ease off.")

    private fun found(vararg s: Sureness, light: Boolean? = null, complete: Boolean = true) = CheckState.Done(EngineCheck(0, s.map { Problem("P0401", null, it) }, light, complete))
    private val none = found()
    private val two = found(Sureness.STORED, Sureness.STORED)
    private val justEnded = LiveModel.Ended(now - 1_000, 42_000, coached = true)
    private val endedBefore = LiveModel.Ended(now - 60_000, 42_000, coached = true)

    private fun words(
        r: RecorderState = plugged, s: LiveSnapshot = running, c: CoachState = quietCoach, check: CheckState = CheckState.Waiting,
        ended: LiveModel.Ended? = null, quietSince: Long? = if (r.link == Link.SILENT) 0 else null, home: Home? = null, troubleSince: Long? = now - 1_000,
    ) = liveWords(LiveFacts(r, s, c, check, ended, quietSince, troubleSince, home, now, 0f) { "just now" })

    private fun says(caption: String, sentence: String, tap: Tap?, got: LiveWords) = assertEquals(Triple(caption, sentence, tap), Triple(got.caption, got.sentence, got.tap))

    // ---- what each thing says

    @Test fun everyFailure() {
        val all = listOf(
            RecorderState(Link.NEEDS_PERMISSION) to "Tap to allow the adapter. Tick “always” and Android asks only once.",
            cableOut to "The cable came out. Push it back in within a minute to carry on.",
            plugged.copy(storageFailed = true) to "The drive couldn’t be saved. Check the space on this phone, then record again.",
            plugged.copy(appFault = true) to "A fault in the app stopped the drive. What came before is saved. Record again.",
            drive.copy(storageLow = true) to "Less than 500 MB left. Marks are still saved, but no messages.",
            RecorderState(Link.NOT_OUR_BOARD) to "This isn’t a Cardiag adapter. The app has left it alone.",
            RecorderState(Link.TOO_OLD) to "This adapter needs newer software. Update it, then plug it in again.",
        )
        // nothing hides a failure as it happens: not the coach speaking, a drive just saved, or problems found
        for ((state, sentence) in all) words(state, off, said.copy(summary = summary(1, 0), speaking = "x"), two, justEnded).let {
            assertEquals(sentence, it.sentence)
            assertTrue(sentence, it.arrives && !it.soft && it.announced)
        }
        assertEquals(Tap.ALLOW, words(RecorderState(Link.NEEDS_PERMISSION)).tap)
    }

    /** The cable is back but Android's question was dismissed: say so, instead of "The cable came out". */
    @Test fun missingPermissionComesBeforeThePausedDrive() = assertEquals(Tap.ALLOW, words(cableOut.copy(link = Link.NEEDS_PERMISSION)).tap)

    /** Trouble with storage or the app is told for 8 s, and then does not hide what the coach says after it began. */
    @Test fun troubleGivesWayToTheCoach() {
        val low = drive.copy(storageLow = true)
        fun at(state: RecorderState, saidAgo: Long, beganAgo: Long) = words(state, c = said.copy(lastSaid = "x" to now - saidAgo), troubleSince = now - beganAgo)
        for (state in listOf(low, plugged.copy(storageFailed = true), plugged.copy(appFault = true))) {
            assertTrue("for 8 s it stays", at(state, saidAgo = 100, beganAgo = 7_999).sentence != "x")
            assertEquals("a newer line", "x", at(state, saidAgo = 100, beganAgo = 8_000).sentence)
            assertTrue("an older line", at(state, saidAgo = 20_000, beganAgo = 9_000).sentence != "x")
            assertTrue("the coach's drive is over", words(state, c = said.copy(driving = false), troubleSince = 0).sentence != said.lastSaid!!.first)
        }
        assertEquals("the cable stays on top", failure(cableOut)!!.sentence, words(cableOut, c = said, troubleSince = 0).sentence)
        assertEquals("the small window too", "Next long stop, try neutral.", pipWords(low, said, null, troubleSinceMs = 0, now))
        assertEquals(failure(low)!!.sentence, pipWords(low, said, null, now - 1_000, now))
        assertEquals("the coach only promised to speak", failure(low)!!.sentence, words(low, c = on, troubleSince = 0).sentence)
    }

    /** An empty answer is the engine saying there are none; only beside problems may there be more. */
    @Test fun aCheckThatIsNotComplete() {
        says("Engine partly checked", "1 engine problem.", Tap.SCAN, words(check = found(Sureness.STORED, complete = false)))
        says("Engine checked just now", "No engine problems.", Tap.SCAN, words(check = found(complete = false)))
    }

    @Test fun theEngineCheck() {
        says("Engine check", "Checking your engine.", null, words(check = CheckState.Checking))
        says("Engine check", "Couldn’t check the engine.", Tap.SCAN, words(check = CheckState.NoAnswer))
        says("Engine checked just now", "No engine problems.", Tap.SCAN, words(check = none))
        says("Engine checked just now", "1 engine problem.", Tap.SCAN, words(check = found(Sureness.STORED)))
        says("Engine checked just now", "2 engine problems.", Tap.SCAN, words(check = two))
        assertEquals("the sure ones are counted", "1 engine problem.", words(check = found(Sureness.STORED, Sureness.PENDING)).sentence)
        assertEquals("1 possible engine problem.", words(check = found(Sureness.PENDING)).sentence)
        assertEquals("2 possible engine problems.", words(check = found(Sureness.PENDING, Sureness.PENDING)).sentence)
        assertEquals("a light nobody explains is not \"no problems\"", "The engine’s warning light is on.", words(check = found(light = true)).sentence)
    }

    /** Before the engine has answered, nothing is said about problems, in any state of the car. */
    @Test fun nothingIsClaimedBeforeTheCheck() {
        for (check in listOf(CheckState.Waiting, CheckState.Checking)) for (r in listOf(plugged, drive, RecorderState(), plugged.copy(link = Link.SILENT))) for (s in listOf(running, off, stranger, unclear))
            assertFalse(words(r, s, check = check, home = Home(null)).sentence.contains("problem"))
    }

    @Test fun theQuietWords() {
        says("Your car", "Ready when you are.", null, words())
        says("Your car", "The ignition is on and the engine is off.", null, words(s = off))
        says("Your car", "Hearing your car.", null, words(s = unclear))
        says("Your car", "Recording this drive.", null, words(drive))
        says("New car", "I can record this car, but can’t read it yet.", null, words(s = stranger))
        says("Your car", "The car has gone quiet. This is normal when the ignition is off.", null, words(plugged.copy(link = Link.SILENT), off))
        assertEquals("not in the moment before the first message", "Hearing your car.", words(plugged.copy(link = Link.SILENT), unclear, quietSince = now - 500).sentence)
    }

    @Test fun awayFromTheCar() {
        fun home(coach: DriveCoach?) = Home(LastDrive(PastDrive(DriveInfo("1", 0), null, coach), emptyList()))
        fun last(coach: DriveCoach?) = words(RecorderState(), LiveSnapshot.Empty, home = home(coach)).sentence
        says("Not plugged in", "See what your car says, and drive it better.", null, words(RecorderState(), LiveSnapshot.Empty, home = Home(null)))
        assertEquals("nothing until the drives were read", "", words(RecorderState(), LiveSnapshot.Empty, home = null).sentence)
        says("Connecting", "Meeting the adapter. This takes a moment.", null, words(RecorderState(Link.CONNECTING), LiveSnapshot.Empty, home = home(null)))
        assertEquals("Your last drive went well.", last(DriveCoach(summary(2, 1), null)))
        assertEquals("Your last drive left something to work on.", last(DriveCoach(summary(1, 2), null)))
        assertEquals("You practised throttle control on your last drive.", last(DriveCoach(null, review)))
        assertEquals("the coach had nothing to say", "Here’s your last drive.", last(DriveCoach(summary(0, 0), null)))
        assertEquals("the coach was off", "Here’s your last drive.", last(null))
    }

    // ---- the coach

    @Test fun theCoachsLastWordsStayAndSoften() {
        words(drive, c = said).let {
            says("Coach · Everything", "Next long stop, try neutral.", null, it)
            assertTrue(it.arrives); assertFalse(it.soft)
            assertFalse("it was said aloud", it.announced)
        }
        fun ago(ms: Long) = said.copy(lastSaid = "x" to now - ms)
        assertFalse(words(drive, c = ago(4_599)).soft)
        assertTrue(words(drive, c = ago(4_600)).soft)
        assertFalse("not while it is still speaking", words(drive, c = ago(5_000).copy(speaking = "x")).soft)
        assertEquals("they stay", "x", words(drive, c = ago(90_000)).sentence)
        assertEquals("on a drive that is not recorded too", "x", words(plugged, c = ago(90_000)).sentence)
        assertEquals("the drive is over", "Ready when you are.", words(plugged, c = said.copy(driving = false)).sentence)
    }

    @Test fun theLessonLeadsItsWords() {
        val chosen = said.copy(lesson = "Throttle control", lessonId = "throttle")
        assertEquals("Coach · Throttle control", words(drive, c = chosen.copy(practising = true)).caption)
        assertEquals("one chosen mid-drive waits for the next", "Coach · Everything", words(drive, c = chosen).caption)
    }

    @Test fun theCoachSaysItWillSpeak() {
        val promise = "I’ll speak when the road is calm."
        assertEquals(promise, words(drive, c = on, check = none).sentence)
        assertEquals("only while recording", "No engine problems.", words(plugged, c = on, check = none).sentence)
        assertEquals("not when it won’t", "No engine problems.", words(drive, c = on.copy(level = Level.SILENT), check = none).sentence)
        assertEquals("No engine problems.", words(drive, c = quietCoach, check = none).sentence)
        val lesson = quietCoach.copy(lesson = "Warm-up", lessonId = "warm-up")
        assertEquals("a lesson speaks with the coach off", "Coach · Warm-up" to promise, words(drive, c = lesson).let { it.caption to it.sentence })
        assertEquals("nor of a car it can’t read", "New car", words(drive, stranger, on.copy(known = false)).caption)
    }

    // ---- after a drive

    @Test fun aSavedDrive() {
        says("This drive · 00:42", "Saved. Two things went well, one to improve.", Tap.DRIVE_DONE, words(s = off, c = done, check = none, ended = justEnded))
        says("This drive · 00:42", "Saved. Lesson done: throttle control.", Tap.DRIVE_DONE, words(s = off, c = done.copy(review = review), ended = justEnded))
        assertEquals("the result stays", Tap.DRIVE_DONE, words(s = off, c = done, ended = endedBefore).tap)
        says("This drive · 00:42", "Saved.", null, words(check = none, ended = justEnded))
        assertEquals("said for a moment", "No engine problems.", words(check = none, ended = endedBefore).sentence)
        says("Your last drive with the coach", "Two things went well, one to improve.", Tap.DRIVE_DONE, words(s = off, c = done))
        assertEquals("also once the car is quiet", Tap.DRIVE_DONE, words(plugged.copy(link = Link.SILENT), off, done, ended = endedBefore).tap)
    }

    /** The coach was off, and still has the result of an older drive: it is not this one's. */
    @Test fun anOlderResultIsNotThisDrives() {
        assertEquals("Saved.", words(s = off, c = done, ended = justEnded.copy(coached = false)).sentence)
        assertEquals("The ignition is on and the engine is off.", words(s = off, c = done, ended = endedBefore.copy(coached = false)).sentence)
    }

    @Test fun whenTheResultWaits() {
        assertEquals("the engine runs", "Ready when you are.", words(c = done).sentence)
        assertEquals("a drive is being recorded", null, words(drive, off, done.copy(on = false)).tap)
        for (check in listOf(two, none, CheckState.Checking, CheckState.NoAnswer))
            assertTrue("today's check comes before an old drive", words(s = off, c = done, check = check).tap != Tap.DRIVE_DONE)
        assertEquals("and so does the quiet car", null, words(plugged.copy(link = Link.SILENT), off, done).tap)
        assertEquals("but not than this one", Tap.DRIVE_DONE, words(s = off, c = done, check = two, ended = endedBefore).tap)
        assertEquals("another car", "New car", words(s = stranger, c = done).caption)
    }

    /** Stop is answered at once, whatever the coach said before it; what it says after is news again. */
    @Test fun stopComesAfterTheCoachsOlderWords() {
        assertEquals("Saved.", words(c = said.copy(lastSaid = "x" to now - 2_000), ended = justEnded).sentence)
        assertEquals("x", words(c = said.copy(lastSaid = "x" to now - 500), ended = justEnded).sentence)
    }

    // ---- what wins

    /** Each line of the table beats all below it. */
    @Test fun theOrder() {
        val everything = said.copy(summary = summary(2, 1))
        assertEquals("a failure", "Less than 500 MB left. Marks are still saved, but no messages.", words(drive.copy(storageLow = true), off, everything, two).sentence)
        assertEquals("the coach", "Next long stop, try neutral.", words(plugged, off, everything, two, endedBefore).sentence)
        assertEquals("the drive just saved", Tap.DRIVE_DONE, words(plugged, off, everything.copy(driving = false), two, justEnded).tap)
        assertEquals("problems", "2 engine problems.", words(plugged.copy(link = Link.SILENT), stranger, check = two).sentence)
        assertEquals("a silent car", "The car has gone quiet. This is normal when the ignition is off.", words(plugged.copy(link = Link.SILENT), stranger, check = none).sentence)
        assertEquals("a car it can’t read", "New car", words(s = stranger, check = none).caption)
        assertEquals("a good check", "No engine problems.", words(s = off, check = none).sentence)
    }

    /** An example is not the car: no check, no drive, no coach, only what its engine does. */
    @Test fun anExampleSpeaksForItselfOnly() = words(plugged.copy(demo = true), c = said, check = two, ended = justEnded).let {
        says("Example", "Idling, steady.", null, it)
        assertFalse("it changes all the time", it.announced)
    }

    // ---- the middle and the small window

    @Test fun whatStandsInTheMiddle() {
        for (link in Link.entries) assertEquals(link.name, if (link == Link.LISTENING || link == Link.SILENT) Middle.ENGINE else Middle.HOME, middle(RecorderState(link), running))
        assertEquals("a drive waiting for its cable keeps its engine", Middle.ENGINE, middle(cableOut, running))
        assertEquals(Middle.NEW_CAR, middle(plugged, stranger))
        assertEquals("also when it falls silent, or its cable is out", listOf(Middle.NEW_CAR, Middle.NEW_CAR), listOf(plugged.copy(link = Link.SILENT), cableOut).map { middle(it, stranger.copy(framesPerSecond = 0)) })
        assertEquals("unclear is not strange", Middle.ENGINE, middle(plugged, unclear))
    }

    @Test fun theSmallWindowSaysTheCoachsLastWordsOrAFailure() {
        assertEquals("Next long stop, try neutral.", pipWords(drive, said, null, null, now))
        assertEquals("The cable came out. Push it back in within a minute to carry on.", pipWords(cableOut, said, null, null, now))
        assertEquals("and nothing else", "", pipWords(drive, on, null, null, now))
    }
}
