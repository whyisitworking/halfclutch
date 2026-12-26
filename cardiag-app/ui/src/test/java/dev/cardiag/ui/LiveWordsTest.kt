package dev.cardiag.ui

import dev.cardiag.check.CheckState
import dev.cardiag.check.EngineCheck
import dev.cardiag.check.Problem
import dev.cardiag.check.Sureness
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.coach.Said
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words of the live screen: what it says, and what wins when several things could be said. */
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

    /** Said at [atMs], and still being said unless it was [over]. */
    private fun line(atMs: Long, act: String = "x", why: String = "y", over: Long? = null) = Said(Remark(atMs, atMs, Reason.EARLY, "$why. $act", act, why), atMs, over)
    private val all = book.lessons.map { it.id }.toSet()
    private val on = CoachState(CoachMode.FEEDBACK, all, known = true)
    private val passive = on.copy(mode = CoachMode.PASSIVE)
    private val said = on.copy(driving = true, lastSaid = line(now - 1_000, "Hold 2nd a bit longer.", "Bit early for 3rd"))
    private fun found(vararg s: Sureness, light: Boolean? = null, complete: Boolean = true) = CheckState.Done(EngineCheck(0, s.map { Problem("P0401", null, it) }, light, complete))
    private val none = found()
    private val two = found(Sureness.STORED, Sureness.STORED)
    private val justEnded = LiveModel.Ended(now - 1_000, 42_000, "7")
    private val endedBefore = LiveModel.Ended(now - 60_000, 42_000, "7")

    private fun words(
        r: RecorderState = plugged, s: LiveSnapshot = running, c: CoachState = on, check: CheckState = CheckState.Waiting,
        ended: LiveModel.Ended? = null, quietSince: Long? = if (r.link == Link.SILENT) 0 else null, troubleSince: Long? = now - 1_000,
        coachSet: Long? = null, autoSet: Long? = null, untold: Boolean = false,
    ) = liveWords(LiveFacts(r, s, c, working(c, book), check, ended, quietSince, troubleSince, now, 0f, coachSet, autoSet, untold) { "just now" })

    private fun says(title: String, under: String, tap: Tap?, got: LiveWords) = assertEquals(Triple(title, under, tap), Triple(got.title, got.under, got.tap))

    // ---- what each thing says

    @Test fun everyFailure() {
        val all = listOf(
            RecorderState(Link.NEEDS_PERMISSION) to "Allow the adapter.",
            cableOut to "Plug it back in.",
            plugged.copy(storageFailed = true) to "Free some space.",
            plugged.copy(appFault = true) to "Press Record again.",
            drive.copy(storageLow = true) to "Free some space.",
            RecorderState(Link.NOT_OUR_BOARD) to "Not our adapter.",
            RecorderState(Link.TOO_OLD) to "Update the adapter.",
        )
        // nothing hides a failure as it happens: not the coach speaking, a drive just saved, or problems found
        for ((state, title) in all) words(state, c = said, check = two, ended = justEnded).let {
            assertEquals(title, it.title)
            assertTrue(title, it.arrives && it.announced && it.under.isNotEmpty())
        }
        assertEquals(Tap.ALLOW, words(RecorderState(Link.NEEDS_PERMISSION)).tap)
    }

    /** The cable is back but Android's question was dismissed: say so, instead of "The cable came out". */
    @Test fun missingPermissionComesBeforeThePausedDrive() = assertEquals(Tap.ALLOW, words(cableOut.copy(link = Link.NEEDS_PERMISSION)).tap)

    /** Trouble with storage or the app is told for 8 s, and then does not hide what the coach says after it began. */
    @Test fun troubleGivesWayToTheCoach() {
        val low = drive.copy(storageLow = true)
        fun at(state: RecorderState, saidAgo: Long, beganAgo: Long) = words(state, c = said.copy(lastSaid = line(now - saidAgo)), troubleSince = now - beganAgo)
        for (state in listOf(low, plugged.copy(storageFailed = true), plugged.copy(appFault = true))) {
            assertTrue("for 8 s it stays", at(state, saidAgo = 100, beganAgo = 7_999).title != "x")
            assertEquals("a newer line", "x", at(state, saidAgo = 100, beganAgo = 8_000).title)
            assertTrue("an older line", at(state, saidAgo = 10_000, beganAgo = 9_000).title != "x")
            assertTrue("the coach's drive is over", words(state, c = said.copy(driving = false), troubleSince = 0).title != "Hold 2nd a bit longer.")
        }
        assertEquals("the cable stays on top", failure(cableOut), words(cableOut, c = said, troubleSince = 0))
        assertEquals("the small window too", "Hold 2nd a bit longer.", pipWords(low, said, null, troubleSinceMs = 0, now, coachSetMs = null))
        assertEquals(failure(low)!!.title, pipWords(low, said, null, now - 1_000, now, null))
        assertEquals("the coach only promised to speak", failure(low), words(low, c = on, troubleSince = 0))
    }

    /** An empty answer is the engine saying there are none; only beside problems may there be more. */
    @Test fun aCheckThatIsNotComplete() {
        says("1 engine problem.", "Engine partly checked", Tap.SCAN, words(check = found(Sureness.STORED, complete = false)))
        says("No engine problems.", "Engine checked just now", Tap.SCAN, words(check = found(complete = false)))
    }

    @Test fun theEngineCheck() {
        says("Checking your engine.", "This takes a moment", null, words(check = CheckState.Checking))
        says("Engine not checked.", "It gave no answer", Tap.SCAN, words(check = CheckState.NoAnswer))
        says("No engine problems.", "Engine checked just now", Tap.SCAN, words(check = none))
        says("1 engine problem.", "Engine checked just now", Tap.SCAN, words(check = found(Sureness.STORED)))
        says("2 engine problems.", "Engine checked just now", Tap.SCAN, words(check = two))
        assertEquals("the sure ones are counted", "1 engine problem.", words(check = found(Sureness.STORED, Sureness.PENDING)).title)
        assertEquals("1 possible engine problem.", words(check = found(Sureness.PENDING)).title)
        assertEquals("2 possible engine problems.", words(check = found(Sureness.PENDING, Sureness.PENDING)).title)
        assertEquals("a light nobody explains is not \"no problems\"", "The engine’s warning light is on.", words(check = found(light = true)).title)
    }

    /** Before the engine has answered, nothing is said about problems, in any state of the car. */
    @Test fun nothingIsClaimedBeforeTheCheck() {
        for (check in listOf(CheckState.Waiting, CheckState.Checking)) for (r in listOf(plugged, drive, RecorderState(), plugged.copy(link = Link.SILENT))) for (s in listOf(running, off, stranger, unclear))
            assertFalse(words(r, s, check = check).title.contains("problem"))
    }

    @Test fun theQuietWords() {
        says("Ready when you are.", "Your car", null, words())
        says("The engine is off.", "The ignition is on", null, words(s = off))
        says("Hearing your car.", "Your car", null, words(s = unclear))
        says("Recording this drive.", "Your car", null, words(drive, c = on.copy(known = null)))
        says("New to Halfclutch.", "I can record it, but not read it yet", null, words(s = stranger))
        says("The car is quiet.", "Normal with the ignition off", null, words(plugged.copy(link = Link.SILENT), off))
        assertEquals("not in the moment before the first message", "Hearing your car.", words(plugged.copy(link = Link.SILENT), unclear, quietSince = now - 500).title)
    }

    @Test fun awayFromTheCar() {
        says("Drive it better.", "See what your car says", null, words(RecorderState(), LiveSnapshot.Empty))
        says("Meeting the adapter.", "This takes a moment", null, words(RecorderState(Link.CONNECTING), LiveSnapshot.Empty))
    }

    // ---- the coach

    /** They stay while they are said and 4 s more, and then only what it works on stands there (D71). */
    @Test fun theCoachsWordsLeaveOnceSaid() {
        words(drive, c = said).let {
            says("Hold 2nd a bit longer.", "Bit early for 3rd", null, it)
            assertTrue(it.arrives)
            assertFalse("it was said aloud", it.announced)
        }
        fun title(ago: Long, over: Long?, r: RecorderState = drive) = words(r, c = said.copy(lastSaid = line(now - ago, over = over?.let { now - it }))).title
        assertEquals("a long one, still being said", "x", title(9_000, null))
        assertEquals("x", title(9_000, 3_999))
        assertEquals("Just drive.", title(9_000, 4_000))
        assertEquals("a voice that never ends", "Just drive.", title(16_000, null))
        says("Just drive.", "This drive", null, words(drive, c = said.copy(lastSaid = line(now - 9_000, over = now - 5_000))))
        assertEquals("on a drive that is not recorded too", "x", title(9_000, 3_999, plugged))
        assertEquals("and then as if nothing was said", "Ready when you are.", title(9_000, 4_000, plugged))
        assertEquals("the drive is over", "Ready when you are.", words(plugged, c = said.copy(driving = false)).title)
    }

    @Test fun theLessonWorkedOnIsNamed() {
        assertEquals("Working on smooth gear changes", words(drive, c = on.copy(focus = setOf("gears"))).under)
        assertEquals("Working on 2 skills", working(on.copy(focus = setOf("gears", "fuel")), book))
        assertEquals("none, or one this version does not have", listOf("This drive", "This drive"), listOf(emptySet(), setOf("gone")).map { working(on.copy(focus = it), book) })
        assertEquals("passive, whatever is on", listOf("Taking notes", "From my notes"), listOf(false, true).map { working(passive.copy(focus = setOf("gears")), book, past = it) })
    }

    @Test fun theCoachSaysItWillSpeak() {
        fun at(ms: Long, c: CoachState = on) = words(drive.copy(sinceMs = now - ms), c = c, check = none)
        says("Just drive.", "I’ll talk you through it", null, at(4_999))
        says("Just drive.", "This drive", null, at(5_000))
        says("Just drive.", "No lesson is on, so I’ll be quiet", null, at(0, on.copy(focus = emptySet())))
        says("Just drive.", "I’ll speak up if a habit is back", null, at(0, on.copy(mode = CoachMode.POLISH)))
        assertEquals("only while recording", "No engine problems.", words(plugged, c = on, check = none).title)
        assertEquals("nor of a car it can’t read", "New to Halfclutch.", words(drive, stranger, on.copy(known = false)).title)
    }

    /** In a drive and out of it, what was pressed last is answered, after anything that failed (D73). */
    @Test fun aPressOfTheCoachsButtonIsAnswered() {
        fun at(ago: Long, mode: CoachMode, r: RecorderState = drive, auto: Long? = null, c: CoachState = on) = words(r, c = c.copy(mode = mode), check = none, coachSet = now - ago, autoSet = auto)
        says("Polish.", "Only when a mistake comes back", null, at(0, CoachMode.POLISH))
        says("Passive.", "I’ll take notes and say nothing", null, at(4_999, CoachMode.PASSIVE))
        says("Feedback.", "I’ll talk you through the drive", null, at(0, CoachMode.FEEDBACK, plugged))
        assertEquals("No engine problems.", at(5_000, CoachMode.FEEDBACK, plugged).title)
        assertEquals("Auto-record was pressed after it", "Auto-record is off.", at(2_000, CoachMode.FEEDBACK, plugged, auto = now - 1_000).title)
        assertEquals("Plug it back in.", at(0, CoachMode.PASSIVE, cableOut).title)
        assertEquals("what was said before it is over", "Polish.", at(1_000, CoachMode.POLISH, c = said.copy(lastSaid = line(now - 2_000))).title)
        assertEquals("what comes after it is not", "x", at(2_000, CoachMode.POLISH, c = said.copy(lastSaid = line(now - 1_000, over = now + 500))).title)
    }

    /** It says what it will do as the drive begins, and then nothing at all until the drive is over (D76). */
    @Test fun aPassiveDrive() {
        fun at(ms: Long) = words(drive.copy(sinceMs = now - ms), c = passive, check = none)
        says("Just drive.", "I’ll take notes", null, at(4_999))
        says("Just drive.", "Taking notes", null, at(5_000))
        assertEquals("made passive, it does not leave its words standing", "Just drive.", words(drive, c = said.copy(mode = CoachMode.PASSIVE)).title)
        says("Drive saved.", "Tap to see my notes", Tap.DRIVE_DONE, words(c = passive, check = none, ended = justEnded))
    }

    // ---- recording by itself

    @Test fun aDriveThatBeganByItselfSaysSoFirst() {
        fun at(ms: Long, c: CoachState = on) = words(drive.copy(sinceMs = now - ms, byItself = true), c = c, check = none).title
        assertEquals(listOf("Recording this drive.", "Just drive.", "Just drive.", "Just drive."), listOf(4_999L, 5_000L, 9_999L, 10_000L).map { at(it) })
        assertEquals("the coach comes first", "Hold 2nd a bit longer.", at(100, said))
    }

    @Test fun whatAutoRecordWillDo() {
        val auto = plugged.copy(auto = true)
        says("Ready to record.", "It starts when you drive off", null, words(auto))
        assertEquals("the check is news", "No engine problems.", words(auto, check = none).title)
        assertEquals("the first time it is told all the same", "Ready to record.", words(auto, check = none, untold = true).title)
        assertEquals("not before problems", "2 engine problems.", words(auto, check = two, untold = true).title)
        assertEquals("Ready to record.", words(auto, check = none, autoSet = now - 4_999).title)
        assertEquals("No engine problems.", words(auto, check = none, autoSet = now - 5_000).title)
        says("Auto-record is on.", "Drives record themselves", null, words(RecorderState(auto = true), LiveSnapshot.Empty, autoSet = now))
        assertEquals("stopped by hand, it does not begin again", "Ready when you are.", words(auto.copy(settled = true)).title)
        says("Auto-record is on.", "Drives record themselves", null, words(auto.copy(strange = true), stranger, autoSet = now))
        says("Auto-record is off.", "Press Record to keep a drive", null, words(plugged, check = none, autoSet = now))
    }

    @Test fun aDriveThatNothingKeeps() {
        fun at(ms: Long) = words(plugged.copy(unrecordedSinceMs = now - ms), c = on, check = none)
        says("Press Record.", "This drive isn’t being recorded", null, at(7_999))
        assertEquals("once is enough", "No engine problems.", at(8_000).title)
    }

    // ---- after a drive

    @Test fun aSavedDrive() {
        says("Drive saved.", "00:42. Tap to see how it went", Tap.DRIVE_DONE, words(check = none, ended = justEnded))
        assertEquals("it stays until it is opened", Tap.DRIVE_DONE, words(check = none, ended = endedBefore).tap)
        assertEquals("also once the car is quiet", Tap.DRIVE_DONE, words(plugged.copy(link = Link.SILENT), off, ended = endedBefore).tap)
        assertEquals("problems come first after a moment", listOf(Tap.DRIVE_DONE, Tap.SCAN), listOf(justEnded, endedBefore).map { words(check = two, ended = it).tap })
        assertEquals("the next drive is under way", null, words(drive, ended = endedBefore).tap)
        says("Drive saved.", "00:42", null, words(ended = justEnded.copy(drive = null)))
    }

    /** Stop is answered at once, whatever the coach said before it; what it says after is news again. */
    @Test fun stopComesAfterTheCoachsOlderWords() {
        assertEquals(Tap.DRIVE_DONE, words(c = said.copy(lastSaid = line(now - 2_000)), ended = justEnded).tap)
        assertEquals("x", words(c = said.copy(lastSaid = line(now - 500)), ended = justEnded).title)
    }

    // ---- what wins

    /** Each line of the table beats all below it. */
    @Test fun theOrder() {
        assertEquals("a failure", "Free some space.", words(drive.copy(storageLow = true), off, said, two).title)
        assertEquals("the coach", "Hold 2nd a bit longer.", words(plugged, off, said, two, endedBefore).title)
        assertEquals("the drive just saved", Tap.DRIVE_DONE, words(plugged, off, said.copy(driving = false), two, justEnded).tap)
        assertEquals("problems", "2 engine problems.", words(plugged.copy(link = Link.SILENT), stranger, check = two).title)
        assertEquals("a silent car", "The car is quiet.", words(plugged.copy(link = Link.SILENT), stranger, check = none).title)
        assertEquals("a car it can’t read", "New to Halfclutch.", words(s = stranger, check = none).title)
        assertEquals("a good check", "No engine problems.", words(s = off, check = none).title)
    }

    /** An example is not the car: no check, no drive, no coach, only what its engine does. */
    @Test fun anExampleSpeaksForItselfOnly() = words(plugged.copy(demo = true), c = said, check = two, ended = justEnded).let {
        says("Idling, steady.", "Example", null, it)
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
        assertEquals("Hold 2nd a bit longer.", pipWords(drive, said, null, null, now, null))
        assertEquals("Plug it back in.", pipWords(cableOut, said, null, null, now, null))
        assertEquals("said before the coach was silenced", "", pipWords(drive, said.copy(mode = CoachMode.PASSIVE), null, null, now, coachSetMs = now))
        assertEquals("and nothing else", "", pipWords(drive, on, null, null, now, null))
    }
}
