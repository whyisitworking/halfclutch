package dev.cardiag.live

/**
 * The gear, told from how fast the engine turns for each km/h: no message says it. Known from recorded drives up to
 * 4th; above it, and wherever it cannot be told, it is not known rather than guessed.
 */
internal object Gears {
    /** Engine speed for each km/h in the gears from the first: more than the one, less than the other. */
    private val PER_KMH = listOf(95.0 to 160.0, 57.0 to 84.0, 34.0 to 45.0, 24.0 to 31.0)

    /** Slower than this, the clutch may be slipping. */
    const val TOLD_FROM_KMH = 7

    /** The gear with [rpmPerKmh], or 0 if there is none. */
    fun told(rpmPerKmh: Double): Int = 1 + PER_KMH.indexOfFirst { rpmPerKmh > it.first && rpmPerKmh < it.second }

    /** The gear in use: 0 is neutral, which only a standing car with its clutch up shows. */
    fun of(rpm: Float?, kmh: Float?, clutch: Boolean?): Int? {
        if (rpm == null || kmh == null || clutch != false) return null
        if (kmh <= 0f) return if (rpm > RUNNING_RPM) 0 else null
        return if (kmh > TOLD_FROM_KMH) told(rpm.toDouble() / kmh).takeIf { it > 0 } else null
    }
}
