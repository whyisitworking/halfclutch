package dev.cardiag.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {
    private val left = mutableListOf<String>()
    private val navigation = Navigation<String> { left += it }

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

    @Test fun aDriveIsPlayedOnlyFromTheList() {
        navigation.showScan(); navigation.play("drive 1")
        assertEquals(Place.Scan, navigation.place.value)
        navigation.back(); navigation.play("drive 1")
        assertEquals(Place.Live, navigation.place.value)
        assertEquals("a drive refused is let go at once", listOf("drive 1", "drive 1"), left)
    }

    @Test fun theListDoesNotOpenFromTheScan() {
        navigation.showScan(); navigation.showDrives()
        assertEquals(Place.Scan, navigation.place.value)
    }

    /** D54: a scan session sits one step below the list of scans, and Back leads to the list. */
    @Test fun aSessionIsOneStepBelowTheScans() {
        val navigation = Navigation<String> { }
        navigation.showSession("s1")
        assertEquals("only from the list", Place.Live, navigation.place.value)
        navigation.showScan()
        navigation.showSession(null, start = true)
        assertEquals(Place.Session(null, start = true), navigation.place.value)
        assertEquals(2, navigation.place.value.depth)
        assertTrue(navigation.back())
        assertEquals(Place.Scan, navigation.place.value)
        assertTrue(navigation.back())
        assertEquals(Place.Live, navigation.place.value)
    }
}
