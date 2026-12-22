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

    @Test fun backGoesOneStepAtATime() {
        navigation.showDrives(); navigation.play("drive 1")
        assertEquals(Place.Playing("drive 1"), navigation.place.value)
        assertTrue(navigation.back()); assertEquals(Place.Drives, navigation.place.value)
        assertEquals("a drive no longer played is let go", listOf("drive 1"), left)
        assertTrue(navigation.back()); assertEquals(Place.Live, navigation.place.value)
        assertFalse("Back at the car is Android's", navigation.back())
    }

    @Test fun anotherDriveTakesThePlaceOfTheOneBeingPlayed() {
        navigation.showDrives(); navigation.play("drive 1"); navigation.play("drive 2")
        assertEquals(listOf("drive 1"), left)
        assertEquals("drive 2", navigation.playing)
    }

    @Test fun theListOpensOnlyFromTheCar() {
        navigation.showDrives(); navigation.play("drive 1"); navigation.showDrives()
        assertEquals("drive 1", navigation.playing)
        navigation.back(); navigation.back()
        assertNull(navigation.playing)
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
        navigation.play("drive 1"); navigation.showScan()
        assertEquals("drive 1", navigation.playing)
    }

    @Test fun aDriveIsNotPlayedFromElsewhere() {
        navigation.showScan(); navigation.play("drive 1")
        assertEquals(Place.Scan, navigation.place.value)
        assertEquals("a drive refused is let go at once", listOf("drive 1"), left)
    }

    /** The last drive opens straight from the car (D64), and Back returns there, also after another took its place. */
    @Test fun theLastDriveReturnsToTheCar() {
        navigation.play("drive 1")
        assertEquals(Place.Playing("drive 1", fromCar = true), navigation.place.value)
        navigation.play("drive 2")
        assertTrue(navigation.back()); assertEquals(Place.Live, navigation.place.value)
        assertEquals(listOf("drive 1", "drive 2"), left)
        navigation.showDrives(); navigation.play("drive 3")
        assertTrue(navigation.back()); assertEquals("from the list, to the list", Place.Drives, navigation.place.value)
    }

    @Test fun theListDoesNotOpenFromTheScan() {
        navigation.showScan(); navigation.showDrives()
        assertEquals(Place.Scan, navigation.place.value)
    }

    @Test fun aLessonIsOneStepDeeperThanTheLessons() {
        navigation.showLessons(); navigation.openLesson("throttle")
        assertEquals(Place.Lesson("throttle"), navigation.place.value)
        assertTrue(navigation.back()); assertEquals(Place.Lessons, navigation.place.value)
        assertTrue(navigation.back()); assertEquals(Place.Live, navigation.place.value)
        assertFalse(navigation.back())
    }

    @Test fun theLessonsOpenOnlyFromTheCar() {
        navigation.showScan(); navigation.showLessons()
        assertEquals(Place.Scan, navigation.place.value)
        navigation.back(); navigation.showDrives(); navigation.showLessons()
        assertEquals(Place.Drives, navigation.place.value)
    }

    @Test fun aLessonOpensOnlyFromTheLessons() {
        navigation.openLesson("throttle")
        assertEquals(Place.Live, navigation.place.value)
        navigation.showLessons(); navigation.openLesson("throttle"); navigation.openLesson("brakes")
        assertEquals(Place.Lesson("throttle"), navigation.place.value)
    }

    @Test fun aLessonsExampleReturnsToItsLesson() {
        navigation.showLessons(); navigation.openLesson("throttle"); navigation.playExample()
        assertEquals("the example plays at the car", Place.Live, navigation.place.value)
        navigation.exampleEnded(board = false)
        assertEquals(Place.Lesson("throttle"), navigation.place.value)
        assertTrue(navigation.back()); assertEquals(Place.Lessons, navigation.place.value)
    }

    @Test fun anExampleIsReturnedFromOnce() {
        navigation.showLessons(); navigation.openLesson("throttle"); navigation.playExample(); navigation.exampleEnded(board = false)
        navigation.back(); navigation.back()
        navigation.exampleEnded(board = false)
        assertEquals("an example is returned from once", Place.Live, navigation.place.value)
        navigation.playExample()
        assertEquals("an example plays only from a lesson's page", Place.Live, navigation.place.value)
        navigation.exampleEnded(board = false)
        assertEquals(Place.Live, navigation.place.value)
    }

    @Test fun anExampleEndedElsewhereLeavesTheScreenAsItIs() {
        navigation.showLessons(); navigation.openLesson("throttle"); navigation.playExample()
        navigation.showDrives(); navigation.exampleEnded(board = false)
        assertEquals(Place.Drives, navigation.place.value)
        navigation.back(); navigation.exampleEnded(board = false)
        assertEquals("and is forgotten", Place.Live, navigation.place.value)
    }

    @Test fun aBoardTakingOverFromAnExampleKeepsTheCar() {
        navigation.showLessons(); navigation.openLesson("throttle"); navigation.playExample()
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

    @Test fun backClosesASheetBeforeItMoves() {
        navigation.openSheet(Sheet.Coach)
        assertEquals(Sheet.Coach, navigation.sheet.value)
        assertTrue("the sheet is the app's to close, even at the car", navigation.back())
        assertNull(navigation.sheet.value); assertEquals(Place.Live, navigation.place.value)
        navigation.showDrives(); navigation.play("drive 1"); navigation.openSheet(Sheet.DriveDone)
        assertTrue(navigation.back())
        assertEquals("the drive is still played", Place.Playing("drive 1"), navigation.place.value)
        assertEquals(emptyList<String>(), left)
        assertTrue(navigation.back()); assertEquals(Place.Drives, navigation.place.value)
    }

    @Test fun aSheetIsGoneAfterLeavingItsPlace() {
        navigation.openSheet(Sheet.Coach); navigation.showLessons()
        assertNull(navigation.sheet.value)
        navigation.back()
        assertNull("not open again on coming back", navigation.sheet.value)
        navigation.showDrives(); navigation.play("drive 1"); navigation.openSheet(Sheet.DriveDone); navigation.play("drive 2")
        assertNull("another drive is another place", navigation.sheet.value)
    }

    @Test fun aSheetIsClosedOnlyWhenItIsTheOneOpen() {
        navigation.openSheet(Sheet.Coach)
        navigation.closeSheet(Sheet.DriveDone)
        assertEquals(Sheet.Coach, navigation.sheet.value)
        navigation.closeSheet(Sheet.Coach)
        assertNull(navigation.sheet.value)
    }

    @Test fun aSheetOpenedWhereNothingMovesStaysOpen() {
        navigation.openSheet(Sheet.DriveDone); navigation.showSession("s1"); navigation.openLesson("throttle")
        assertEquals("nothing moved", Sheet.DriveDone, navigation.sheet.value)
        navigation.exampleEnded(board = false)
        assertEquals(Sheet.DriveDone, navigation.sheet.value)
    }

    /** An example's screen, or the small window, shows the car without its sheet: it is closed, not raised again on coming back. */
    @Test fun aSheetIsClosedWhenItsPlaceIsShownOtherwise() {
        navigation.openSheet(Sheet.Coach)
        navigation.shownOtherwise()
        assertNull(navigation.sheet.value)
        assertEquals("the place stays", Place.Live, navigation.place.value)
        navigation.showDrives(); navigation.play("drive 1"); navigation.openSheet(Sheet.DriveDone)
        navigation.shownOtherwise()
        assertNull(navigation.sheet.value)
        assertEquals(Place.Playing("drive 1"), navigation.place.value)
    }
}
