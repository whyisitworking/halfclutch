package dev.cardiag.ui

import dev.cardiag.recording.ScanPress
import dev.cardiag.recording.ScanRefusal
import dev.cardiag.recording.ScanState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ScanSessionLinkTest {
    private var now = ScanState(why = ScanRefusal.LISTENING)
    private val started = mutableListOf<String?>()
    private val press = ScanPress({ now }, { 0L }) { _, _, scan, _ -> started += scan }
    private val navigation = Navigation<String> {}
    private val link = ScanSessionLink(press, navigation)

    private fun newSession() { navigation.showScan(); navigation.showSession(null) }

    @Test fun thePressIsMetWhenTheCarAllowsIt() {
        newSession(); press.press(null)
        assertEquals("the car is still being got to know", emptyList<String?>(), started)
        link.step(ScanState(canStart = true), navigation.place.value)
        assertEquals(listOf<String?>(null), started)
        assertNull(press.wish.value)
    }

    @Test fun thePressWaitsWhileTheCarIsGotToKnow() {
        newSession(); press.press(null)
        link.step(ScanState(why = ScanRefusal.READING_SPEED), navigation.place.value)
        assertNotNull(press.wish.value)
    }

    @Test fun leavingTheScanDropsThePress() {
        newSession(); press.press(null)
        navigation.back()
        link.step(ScanState(canStart = true), navigation.place.value)
        assertEquals("nothing is sent for a scan left", emptyList<String?>(), started)
        assertNull(press.wish.value)
    }

    @Test fun aNewSessionShownTakesTheIdOfTheScanItBegan() {
        newSession()
        link.step(ScanState(running = true, id = "scan 1"), navigation.place.value)
        assertEquals(Place.Session("scan 1"), navigation.place.value)
    }

    @Test fun aScanBegunElsewhereMovesNothing() {
        navigation.showScan(); navigation.showSession("scan 0")
        link.step(ScanState(running = true, id = "scan 1"), navigation.place.value)
        assertEquals(Place.Session("scan 0"), navigation.place.value)
        navigation.back(); navigation.back()
        link.step(ScanState(running = true, id = "scan 1"), navigation.place.value)
        assertEquals(Place.Live, navigation.place.value)
    }

    @Test fun aScanNotRunningGivesNoId() {
        newSession()
        link.step(ScanState(id = "scan 1"), navigation.place.value)
        assertEquals(Place.Session(null), navigation.place.value)
    }
}
