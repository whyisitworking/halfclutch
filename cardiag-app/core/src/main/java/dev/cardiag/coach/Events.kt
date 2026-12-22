package dev.cardiag.coach

/** Which slowing, change of gear, pull-away and cruise a moment belongs to, counted through the drive. */
data class Marks(val slowing: Int = 0, val shift: Int = 0, val start: Int = 0, val cruise: Int = 0) {
    /** The count for what a rule is about ([Rule.about]); null for what has no events of its own. */
    operator fun get(about: String): Int? = when (about) {
        "slowing" -> slowing
        "shift" -> shift
        "start" -> start
        "cruise" -> cruise
        else -> null
    }

    /** The counts a new drive begins with, so that its events are none of the last one's. */
    fun next() = Marks(slowing + 1, shift + 1, start + 1, cruise + 1)
}

/**
 * Tells one event from the next. A slowing begins when a car that has sped up by [RISE_KMH] lifts off, brakes or loses as
 * much again, and lasts until the next begins, so all that is found about it, however late, is about the same one. A
 * change of gear begins as the foot lifts for it, or with the clutch; a pull-away as the car leaves a standstill; a
 * cruise after each touch of the brake or the clutch. A signal not known begins nothing.
 */
class Events(from: Marks = Marks()) {
    var marks = from
        private set

    private var lowKmh = Float.MAX_VALUE
    private var peakKmh = 0f
    private var spedUp = false
    private var liftAt: Long? = null
    private val pressed = Edge()
    private val clutched = Edge()
    private val braked = Edge()
    private val standing = Edge()

    fun add(m: Moment) {
        val lifted = m.pedal?.let { pressed.update(it > REST_PCT) } == false
        val clutch = m.clutch?.let(clutched::update) == true
        val brake = m.brake?.let(braked::update) == true
        if (clutch || brake) marks = marks.copy(cruise = marks.cruise + 1)
        val kmh = m.kmh ?: return
        if (standing.update(kmh < STANDING_KMH) == false) marks = marks.copy(start = marks.start + 1)
        if (kmh >= STANDING_KMH) {
            val lift = liftAt
            if (lifted || clutch && (lift == null || m.tMs - lift > LIFT_TO_CLUTCH_MS)) marks = marks.copy(shift = marks.shift + 1)
            if (lifted) liftAt = m.tMs
        }
        slowing(m, kmh)
    }

    private fun slowing(m: Moment, kmh: Float) {
        lowKmh = minOf(lowKmh, kmh)
        if (!spedUp && kmh >= lowKmh + RISE_KMH) { spedUp = true; peakKmh = kmh }
        if (!spedUp) return
        peakKmh = maxOf(peakKmh, kmh)
        val footOff = m.pedal != null && m.pedal <= REST_PCT && m.clutch != true
        if (!footOff && m.brake != true && kmh > peakKmh - RISE_KMH) return
        marks = marks.copy(slowing = marks.slowing + 1)
        spedUp = false
        lowKmh = kmh
    }

    private companion object {
        const val RISE_KMH = 3f
        const val REST_PCT = 5f
        const val LIFT_TO_CLUTCH_MS = 1_500L
    }
}
