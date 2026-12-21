package dev.cardiag.asking

/**
 * When a drive stops asking (design §3). Ten missed replies in a row (with the bus alive: the caller counts only those)
 * pause asking for [PAUSE_MS]; the third time, asking is off for the rest of the drive. A board fault with the bus
 * alive, and the engine not starting, turns it off for the rest of the drive at once ([offByFault]); a fault around
 * key-off or cranking is expected and not counted. Two drives in a row off by fault turn asking off for the car; that is
 * kept in the scan store, not here. Not thread-safe: the reader thread's alone.
 */
class Backoff(private val now: () -> Long) {
    private var run = 0
    private var pauses = 0
    private var pausedUntil = Long.MIN_VALUE
    private var offWhy: String? = null

    /** Off for the rest of the drive because of a board fault. */
    var offByFault = false
        private set

    /** Off for the rest of the drive, for whatever reason. */
    val off: Boolean get() = offWhy != null

    val asking: Boolean get() = offWhy == null && now() >= pausedUntil

    /** Why it is not asking now, or null. */
    val why: String? get() = offWhy ?: if (now() < pausedUntil) PAUSED else null

    fun fault(busAlive: Boolean, engineStarting: Boolean) {
        if (!busAlive || engineStarting || off) return
        offWhy = BOARD_FAULT
        offByFault = true
    }

    fun missed() {
        if (!asking) return
        if (++run < MISSES) return
        run = 0
        if (++pauses >= MOST_PAUSES) offWhy = NO_REPLIES else pausedUntil = now() + PAUSE_MS
    }

    fun answered() { run = 0 }

    companion object {
        const val BOARD_FAULT = "board fault"
        const val NO_REPLIES = "no replies"
        const val PAUSED = "paused: no replies"
        const val MISSES = 10
        const val MOST_PAUSES = 3
        const val PAUSE_MS = 60_000L
    }
}
