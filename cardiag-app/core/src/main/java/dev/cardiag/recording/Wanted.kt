package dev.cardiag.recording

import dev.cardiag.coach.CoachState

/** When the app's long-lived parts run, read off the recorder, the scan and the coach; the app only follows these. */
object Wanted {
    /**
     * The coach's clock: it sees the messages stop, and keeps its file, while a board is there or a drive has not ended.
     * A cable pulled out is only silence to it, so plugging back in at once is the same drive.
     */
    fun coachClock(r: RecorderState, c: CoachState) = r.connected || c.driving

    /** The coach watches the phone while it is on, or a lesson is chosen, and the car is there; rows are saved only while recording. */
    fun motion(r: RecorderState, c: CoachState) = r.recording || ((c.on || c.lessonId != null) && r.connected && !r.demo)

    /** The recording service. Android allows it only with a real device, so a sample records only while the app is open. */
    fun service(r: RecorderState, s: ScanState) = (r.recording && !r.demoDrive) || (s.running && !r.demo)
}
