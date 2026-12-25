package dev.cardiag.ui

import dev.cardiag.check.CheckState
import dev.cardiag.check.EngineCheck
import dev.cardiag.check.Problem
import dev.cardiag.check.Sureness
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.LessonBook
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one sentence of the live screen: what it says, and what wins when several things could be said. */
class LiveWordsTest {
    private val now = 100_000L
    private val book = LessonBook.load()
    private val running = LiveSnapshot(true, 1073, 17, 0, 780f, 0f, .12f, 88f)
    private val off = running.copy(engine = 0f)
    private val stranger = LiveSnapshot(false, 1073, 40, 0, null, null, null, null)
    private val unclear = stranger.copy(known = null)

    private val plugged = RecorderState(Link.LISTENING)
    private val drive = plugged.copy(recording = true, sinceMs = 0)
    private val cableOut = drive.copy(link = Link.NONE, paused = true)

    private val quietCoach = CoachState(known = true)
    private val on = CoachState(on = true, known = true)
    private val said = on.copy(driving = true, lastSaid = "Bit early for 3rd. Hold 2nd a little longer." to now - 1_000)
    private fun found(vararg s: Sureness, light: Boolean? = null, complete: Boolean = true) = CheckState.Done(EngineCheck(0, s.map { Problem("P0401", null, it) }, light, complete))
    private val none = found()
    private val two = found(Sureness.STORED, Sureness.STORED)
    private val justEnded = LiveModel.Ended(now - 1_000, 42_000, "7")
    private val endedBefore = LiveModel.Ended(now - 60_000, 42_000, "7")

    private fun words(
        r: RecorderState = plugged, s: LiveSnapshot = running, c: CoachState = quietCoach, check: CheckState = CheckState.Waiting,
        ended: LiveModel.Ended? = null, quietSince: Long? = if (r.link == Link.SILENT) 0 else null, troubleSince: Long? = now - 1_000,
    ) = liveWords(LiveFacts(r, s, c, working(c.focus, book), check, ended, quietSince, troubleSince, now, 0f) { "just now" })

    private fun says(caption: String, sentence: String, tap: Tap?, got: LiveWords) = assertEquals(Triple(caption, sentence, tap), Triple(got.caption, got.sentence, got.tap))

    // ---- what each thing says

    @Test fun everyFailure() {
        val all = listOf(
            RecorderState(Link.NEEDS_PERMISSION) to "Tap to allow the adapter. Tick “always” and Android asks only once.",
            cableOut to "The cable came out. Push it back in within a minute to carry on.",
            plugged.copy(storageFailed = true) to "The drive couldn’t be saved. Check the space on this phone, then record again.",
            plugged.copy(appFault = true) to "A fault in the app stopped the drive. What came before is saved. Record again.",
            drive.copy(storageLow = true) to "Less than 500 MB left. Marks are still saved, but no messages.",
            RecorderState(Link.NOT_OUR_BOARD) to "This isn’t a Halfclutch adapter. The app has left it alone.",
            RecorderState(Link.TOO_OLD) to "This adapter needs newer software. Update it, then plug it in again.",
        )
        // nothing hides a failure as it happens: not the coach speaking, a drive just saved, or problems found
        for ((state, sentence) in all) words(state, off, said, two, justEnded).let {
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
        assertEquals("the small window too", "Bit early for 3rd. Hold 2nd a little longer.", pipWords(low, said, null, troubleSinceMs = 0, now))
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
            assertFalse(words(r, s, check = check).sentence.contains("problem"))
    }

    @Test fun theQuietWords() {
        says("Your car", "Ready when you are.", null, words())
        says("Your car", "The ignition is on and the engine is off.", null, words(s = off))
        says("Your car", "Hearing your car.", null, words(s = unclear))
        says("Your car", "Recording this drive.", null, words(drive, c = CoachState()))
        says("New car", "I can record this car, but can’t read it yet.", null, words(s = stranger))
        says("Your car", "The car has gone quiet. This is normal when the ignition is off.", null, words(plugged.copy(link = Link.SILENT), off))
        assertEquals("not in the moment before the first message", "Hearing your car.", words(plugged.copy(link = Link.SILENT), unclear, quietSince = now - 500).sentence)
    }

    @Test fun awayFromTheCar() {
        says("Not plugged in", "See what your car says, and drive it better.", null, words(RecorderState(), LiveSnapshot.Empty))
        says("Connecting", "Meeting the adapter. This takes a moment.", null, words(RecorderState(Link.CONNECTING), LiveSnapshot.Empty))
    }

    // ---- the coach

    @Test fun theCoachsLastWordsStayAndSoften() {
        words(drive, c = said).let {
            says("Working on everything", "Bit early for 3rd. Hold 2nd a little longer.", null, it)
            assertTrue(it.arrives); assertFalse(it.soft)
            assertFalse("it was said aloud", it.announced)
        }
        fun ago(ms: Long) = said.copy(lastSaid = "x" to now - ms)
        assertFalse(words(drive, c = ago(4_599)).soft)
        assertTrue(words(drive, c = ago(4_600)).soft)
        assertEquals("they stay", "x", words(drive, c = ago(90_000)).sentence)
        assertEquals("on a drive that is not recorded too", "x", words(plugged, c = ago(90_000)).sentence)
        assertEquals("the drive is over", "Ready when you are.", words(plugged, c = said.copy(driving = false)).sentence)
    }

    @Test fun theLessonWorkedOnIsNamed() {
        assertEquals("Working on smooth gear changes", words(drive, c = said.copy(focus = "gears")).caption)
        assertEquals("one this version does not have", "Working on everything", working("gone", book))
    }

    @Test fun theCoachSaysItWillSpeak() {
        says("Working on everything", "Just drive. I’ll speak up when it helps.", null, words(drive, c = on, check = none))
        assertEquals("only while recording", "No engine problems.", words(plugged, c = on, check = none).sentence)
        assertEquals("nor of a car it can’t read", "New car", words(drive, stranger, on.copy(known = false)).caption)
    }

    /** Off, it says so as the drive begins, and then the engine's own words stand there, as for a past drive (D66). */
    @Test fun aDriveWithTheCoachOff() {
        fun at(ms: Long, check: CheckState = none) = words(drive.copy(sinceMs = now - ms), c = quietCoach, check = check)
        says("This drive", "The coach is off.", null, at(2_999, two))
        says("This drive", "Idling, steady.", null, at(3_000))
        assertFalse("they change all the time", at(3_000).announced)
        assertEquals("problems are told first", "2 engine problems.", at(3_000, two).sentence)
        assertEquals("turned off, it does not leave its words standing", "Idling, steady.", words(drive, c = said.copy(on = false)).sentence)
    }

    // ---- after a drive

    @Test fun aSavedDrive() {
        says("This drive · 00:42", "Saved. Tap to see how it went.", Tap.DRIVE_DONE, words(check = none, ended = justEnded))
        assertEquals("it stays until it is opened", Tap.DRIVE_DONE, words(check = none, ended = endedBefore).tap)
        assertEquals("also once the car is quiet", Tap.DRIVE_DONE, words(plugged.copy(link = Link.SILENT), off, ended = endedBefore).tap)
        assertEquals("problems come first after a moment", listOf(Tap.DRIVE_DONE, Tap.SCAN), listOf(justEnded, endedBefore).map { words(check = two, ended = it).tap })
        assertEquals("the next drive is under way", null, words(drive, ended = endedBefore).tap)
        says("This drive · 00:42", "Saved.", null, words(ended = justEnded.copy(drive = null)))
    }

    /** Stop is answered at once, whatever the coach said before it; what it says after is news again. */
    @Test fun stopComesAfterTheCoachsOlderWords() {
        assertEquals(Tap.DRIVE_DONE, words(c = said.copy(lastSaid = "x" to now - 2_000), ended = justEnded).tap)
        assertEquals("x", words(c = said.copy(lastSaid = "x" to now - 500), ended = justEnded).sentence)
    }

    // ---- what wins

    /** Each line of the table beats all below it. */
    @Test fun theOrder() {
        val everything = said
        assertEquals("a failure", "Less than 500 MB left. Marks are still saved, but no messages.", words(drive.copy(storageLow = true), off, everything, two).sentence)
        assertEquals("the coach", "Bit early for 3rd. Hold 2nd a little longer.", words(plugged, off, everything, two, endedBefore).sentence)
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
        assertEquals("Bit early for 3rd. Hold 2nd a little longer.", pipWords(drive, said, null, null, now))
        assertEquals("The cable came out. Push it back in within a minute to carry on.", pipWords(cableOut, said, null, null, now))
        assertEquals("and nothing else", "", pipWords(drive, on, null, null, now))
    }
}
