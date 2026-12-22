package dev.cardiag.ui

import dev.cardiag.recording.ScanPress
import dev.cardiag.recording.ScanState

/**
 * Joins the scan to where the user is: the press waiting for the car is met or dropped as the car changes, and dropped
 * when the scan is left; a new session shown takes the id of the scan it began. Call [step] on every change of either.
 */
class ScanSessionLink(private val press: ScanPress, private val navigation: Navigation<*>) {
    fun step(s: ScanState, place: Place<*>) {
        if (place is Place.Session) press.step(s) else press.drop()
        if (s.running) s.id?.let(navigation::sessionStarted)
    }
}
