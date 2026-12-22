package dev.cardiag.drive

/**
 * Decides when the coach's drive starts and ends, apart from any recording ([DriveLifecycle]): it starts at the first
 * moment with the engine turning at [runningRpm] or more, and ends when no message has come for over 2 s, when the
 * app leaves the front, or when nobody watches. A stall does not end it. No clock of its own.
 */
class EngineRun(private val runningRpm: Float) {
    var running = false
        private set

    /** When the last message came; a drive ended by silence ended here. */
    var lastHeardMs = 0L
        private set

    /** A message came at [tMs]. */
    fun heard(tMs: Long) {
        lastHeardMs = tMs
    }

    /** A moment with the engine at [rpm], null if not known: true if it starts the drive. */
    fun starts(rpm: Float?): Boolean {
        if (running || (rpm ?: 0f) < runningRpm) return false
        running = true
        return true
    }

    /** Call often: true if the car has gone silent, which ends the drive. */
    fun endsInSilence(tMs: Long): Boolean = running && tMs - lastHeardMs > END_MS && end()

    /** The app is no longer in front: true if that ends the drive. */
    fun endsLeavingFront(): Boolean = end()

    /** Nobody watches any more (the coach is off and no lesson is chosen): true if that ends the drive. */
    fun endsUnwatched(): Boolean = end()

    private fun end(): Boolean {
        if (!running) return false
        running = false
        return true
    }

    private companion object {
        const val END_MS = 2_000L
    }
}
