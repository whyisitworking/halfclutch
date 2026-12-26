package dev.cardiag.coach

/**
 * Says a past drive's remarks aloud as it plays, each at the moment it would have been said while driving (D66). It
 * has no clock: [follow] tells it where the drive is, with every frame. Anything but playing on from where it was, such
 * as a pause, a drag along the line or the coach turned off, cuts what is being said.
 */
class Retelling(private val voice: CoachVoice?) {
    private var at = -1L
    @Volatile private var phrase = 0
    @Volatile private var speaking = false
    /** The newest one that has come up and is not yet said. */
    private var next: Remark? = null

    /** The drive is at [positionMs], and moves by itself if it [plays]. [remarks] are those that may be said, in order; none while the coach is off. */
    fun follow(positionMs: Long, plays: Boolean, remarks: List<Remark>) {
        val from = at
        at = positionMs
        if (!plays || remarks.isEmpty() || positionMs < from || positionMs - from > LONGEST_STEP_MS) return stop()
        if (positionMs > from) remarks.lastOrNull { it.tMs in from + 1..positionMs }?.let { next = it }
        if (speaking) return
        val r = next ?: return
        next = null
        // it waited for another to be said, and is no longer about now
        if (positionMs - r.tMs > LATE_MS) return
        val v = voice ?: return
        val mine = ++phrase
        speaking = true
        v.say(r.text, r.chime) { if (mine == phrase) speaking = false }
    }

    fun stop() {
        next = null
        if (!speaking) return
        speaking = false
        phrase++
        voice?.stop()
    }

    private companion object {
        /** The longest step a playing drive takes between two frames (DrivePlayer). */
        const val LONGEST_STEP_MS = 2_000L
        const val LATE_MS = 2_000L
    }
}
