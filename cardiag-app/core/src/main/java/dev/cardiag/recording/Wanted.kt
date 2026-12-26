package dev.cardiag.recording

import dev.cardiag.coach.CoachState

/** When the app's long-lived parts run, read off the recorder, the scan and the coach; the app only follows these. */
object Wanted {
    /**
     * The coach's clock: it sees the messages stop while a board is there or a drive has not ended.
     * A cable pulled out is only silence to it, so plugging back in at once is the same drive.
     */
    fun coachClock(r: RecorderState, c: CoachState) = r.connected || c.driving

    /** The coach watches the phone while it is on, aloud or silent, and the car is there; rows are saved only while recording. */
    fun motion(r: RecorderState, c: CoachState) = r.recording || (c.on && r.connected && !r.demo)

    /**
     * The recording service, also while a drive is waited for ([BoardKeeper.waiting]): it can only be started while the app is seen, and the car
     * may move off with the phone already in a pocket (D71). Once it has ended, with the ignition off for a moment, it could not be started again from a pocket. Android allows it only with a real device, so a sample
     * records only while the app is open.
     */
    fun service(r: RecorderState, s: ScanState, waiting: Boolean) = (r.recording && !r.demoDrive) || (s.running && !r.demo) || waiting
}
