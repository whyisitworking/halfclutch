package dev.cardiag.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {
    private val left = mutableListOf<String>()
    private val navigation = Navigation<String> { left += it }

    /** A new session is shown only from the scans: elsewhere (a tap that came with Back) it is not, and says so, so nothing is pressed. */
    @Test fun aSessionIsShownOnlyFromTheScans() {
        assertFalse(navigation.showSession(null))
        assertEquals(Place.Live, navigation.place.value)
        navigation.showScan()
        assertTrue(navigation.showSession(null))
        assertEquals(Place.Session(null), navigation.place.value)
    }

    /** What a swipe shows before it is let go is where it then leads. */
    @Test fun behindIsWhereBackLeads() {
        val drive = Place.Drive("drive 1")
        val all = listOf(Place.Drives, Place.Scan, Place.Practice, Place.Session("s"), Place.Lesson<String>("l"), Place.Lesson("l", drive), drive, Place.Drive("drive 1", fromCar = true), Place.Playing(drive))
        val behind = listOf(Place.Live, Place.Live, Place.Live, Place.Scan, Place.Practice, drive, Place.Drives, Place.Live, drive)
        assertEquals(behind, all.map { it.behind() })
        assertEquals("one step up each, to where they came from", emptyList<Any>(), all.filter { it.behind()!!.depth >= it.depth })
        assertNull("Android's", Place.Live.behind())
    }

    @Test fun backGoesOneStepAtATime() {
        navigation.showDrives(); navigation.open("drive 1")
        assertEquals(Place.Drive("drive 1"), navigation.place.value)
        assertTrue(navigation.play())
        assertEquals("drive 1", navigation.playing); assertNull(navigation.shown)
        assertTrue(navigation.back()); assertEquals("from playing it, to its page", "drive 1", navigation.shown)
        assertEquals("which still has it", emptyList<String>(), left)
        assertTrue(navigation.back()); assertEquals(Place.Drives, navigation.place.value)
        assertEquals("a drive no longer looked at is let go", listOf("drive 1"), left)
        assertTrue(navigation.back()); assertEquals(Place.Live, navigation.place.value)
        assertFalse("Back at the car is Android's", navigation.back())
    }

    @Test fun anotherDriveTakesThePlaceOfTheOneShown() {
        navigation.showDrives(); navigation.open("drive 1"); navigation.open("drive 2")
        assertEquals(listOf("drive 1"), left)
        assertEquals("drive 2", navigation.shown)
    }

    @Test fun onlyADriveShownIsPlayed() {
        assertFalse(navigation.play())
        navigation.showDrives(); assertFalse(navigation.play())
        assertEquals(Place.Drives, navigation.place.value)
        navigation.open("drive 1"); navigation.play()
        assertFalse(navigation.play())
        navigation.open("drive 2")
        assertEquals("not in the middle of another", "drive 1", navigation.playing)
        assertEquals(listOf("drive 2"), left)
    }

    @Test fun theListOpensOnlyFromTheCar() {
        navigation.showDrives(); navigation.open("drive 1"); navigation.showDrives()
        assertEquals("drive 1", navigation.shown)
        navigation.back(); navigation.back()
        assertNull(navigation.shown)
    }

    /** From the page of a drive that needs it, a lesson comes back to that page. */
    @Test fun aLessonFromADriveReturnsToIt() {
        navigation.showDrives(); navigation.open("drive 1"); navigation.openLesson("gears")
        assertEquals(3, navigation.place.value.depth)
        assertTrue(navigation.back()); assertEquals(Place.Drive("drive 1"), navigation.place.value)
        assertEquals(emptyList<String>(), left)
        navigation.openLesson("gears"); navigation.showPractice()
        assertEquals("chosen to work on", Place.Practice, navigation.place.value)
        assertEquals("the drive is let go", listOf("drive 1"), left)
        assertTrue(navigation.back()); assertEquals(Place.Live, navigation.place.value)
    }

    @Test fun anExampleFromADrivesLesson() {
        val lesson = Place.Lesson("gears", Place.Drive("drive 1"))
        navigation.showDrives(); navigation.open("drive 1"); navigation.openLesson("gears"); navigation.playExample(); navigation.exampleEnded(board = false)
        assertEquals(lesson, navigation.place.value)
        assertEquals(emptyList<String>(), left)
        navigation.playExample(); navigation.exampleEnded(board = true)
        assertEquals("a real adapter came", Place.Live, navigation.place.value)
        assertEquals("nothing leads back to the drive", listOf("drive 1"), left)
    }

    @Test fun theScanIsOneStepDeeperThanTheCar() {
        navigation.showScan()
        assertEquals(Place.Scan, navigation.place.value)
        assertTrue(navigation.back()); assertEquals(Place.Live, navigation.place.value)
        assertFalse(navigation.back())
    }

    @Test fun theScanOpensOnlyFromTheCar() {
        navigation.showDrives(); navigation.showScan()
        assertEquals(Place.Drives, navigation.place.value)
        navigation.open("drive 1"); navigation.showScan()
        assertEquals("drive 1", navigation.shown)
    }

    @Test fun aDriveIsNotOpenedFromElsewhere() {
        navigation.showScan(); navigation.open("drive 1")
        assertEquals(Place.Scan, navigation.place.value)
        assertEquals("a drive refused is let go at once", listOf("drive 1"), left)
    }

    /** The last drive opens straight from the car (D64), and Back returns there, also after another took its place. */
    @Test fun theLastDriveReturnsToTheCar() {
        navigation.open("drive 1")
        assertEquals(Place.Drive("drive 1", fromCar = true), navigation.place.value)
        navigation.open("drive 2")
        assertTrue(navigation.back()); assertEquals(Place.Live, navigation.place.value)
        assertEquals(listOf("drive 1", "drive 2"), left)
        navigation.showDrives(); navigation.open("drive 3")
        assertTrue(navigation.back()); assertEquals("from the list, to the list", Place.Drives, navigation.place.value)
    }

    @Test fun theListDoesNotOpenFromTheScan() {
        navigation.showScan(); navigation.showDrives()
        assertEquals(Place.Scan, navigation.place.value)
    }

    @Test fun aLessonIsOneStepDeeperThanPractice() {
        navigation.showPractice(); navigation.openLesson("throttle")
        assertEquals(Place.Lesson<String>("throttle"), navigation.place.value)
        assertTrue(navigation.back()); assertEquals(Place.Practice, navigation.place.value)
        assertTrue(navigation.back()); assertEquals(Place.Live, navigation.place.value)
        assertFalse(navigation.back())
    }

    @Test fun practiceOpensOnlyFromTheCar() {
        navigation.showScan(); navigation.showPractice()
        assertEquals(Place.Scan, navigation.place.value)
        navigation.back(); navigation.showDrives(); navigation.showPractice()
        assertEquals(Place.Drives, navigation.place.value)
    }

    @Test fun aLessonOpensOnlyFromTheLessons() {
        navigation.openLesson("throttle")
        assertEquals(Place.Live, navigation.place.value)
        navigation.showPractice(); navigation.openLesson("throttle"); navigation.openLesson("brakes")
        assertEquals(Place.Lesson<String>("throttle"), navigation.place.value)
    }

    @Test fun aLessonsExampleReturnsToItsLesson() {
        navigation.showPractice(); navigation.openLesson("throttle"); navigation.playExample()
        assertEquals("the example plays at the car", Place.Live, navigation.place.value)
        navigation.exampleEnded(board = false)
        assertEquals(Place.Lesson<String>("throttle"), navigation.place.value)
        assertTrue(navigation.back()); assertEquals(Place.Practice, navigation.place.value)
    }

    @Test fun anExampleIsReturnedFromOnce() {
        navigation.showPractice(); navigation.openLesson("throttle"); navigation.playExample(); navigation.exampleEnded(board = false)
        navigation.back(); navigation.back()
        navigation.exampleEnded(board = false)
        assertEquals("an example is returned from once", Place.Live, navigation.place.value)
        navigation.playExample()
        assertEquals("an example plays only from a lesson's page", Place.Live, navigation.place.value)
        navigation.exampleEnded(board = false)
        assertEquals(Place.Live, navigation.place.value)
    }

    @Test fun anExampleEndedElsewhereLeavesTheScreenAsItIs() {
        navigation.showPractice(); navigation.openLesson("throttle"); navigation.playExample()
        navigation.showDrives(); navigation.exampleEnded(board = false)
        assertEquals(Place.Drives, navigation.place.value)
        navigation.back(); navigation.exampleEnded(board = false)
        assertEquals("and is forgotten", Place.Live, navigation.place.value)
    }

    @Test fun aBoardTakingOverFromAnExampleKeepsTheCar() {
        navigation.showPractice(); navigation.openLesson("throttle"); navigation.playExample()
        navigation.exampleEnded(board = true)
        assertEquals(Place.Live, navigation.place.value)
        navigation.exampleEnded(board = false)
        assertEquals("and the example is forgotten", Place.Live, navigation.place.value)
    }

    /** D54: a scan session sits one step below the list of scans, and Back leads to the list. */
    @Test fun aSessionIsOneStepBelowTheScans() {
        val navigation = Navigation<String> { }
        navigation.showSession("s1")
        assertEquals("only from the list", Place.Live, navigation.place.value)
        navigation.showScan()
        navigation.showSession(null)
        assertEquals(Place.Session(null), navigation.place.value)
        assertEquals(2, navigation.place.value.depth)
        assertTrue(navigation.back())
        assertEquals(Place.Scan, navigation.place.value)
        assertTrue(navigation.back())
        assertEquals(Place.Live, navigation.place.value)
    }

    /** A new session becomes the scan the clerk made for it, so coming back to it shows that scan, not a new page. */
    @Test fun aNewSessionTakesItsScansId() {
        navigation.showScan(); navigation.showSession(null)
        navigation.sessionStarted("s2")
        assertEquals(Place.Session("s2"), navigation.place.value)
        navigation.sessionStarted("s3")
        assertEquals("a session with its scan keeps it", Place.Session("s2"), navigation.place.value)
        navigation.back(); navigation.sessionStarted("s4")
        assertEquals("nowhere else", Place.Scan, navigation.place.value)
    }
}
