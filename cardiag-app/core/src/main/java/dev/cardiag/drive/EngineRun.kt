package dev.cardiag.drive

/**
 * Decides when the coach's drive starts and ends, apart from any recording ([DriveLifecycle]): it starts at the first
 * moment with the engine turning at [runningRpm] or more, and ends when no message has come for over 2 s, when the
 * app leaves the front, or when nobody watches. A stall does not end it. No clock of its own.
 */
class EngineRun(private val runningRpm: Float) {
    enum class Effect { START, END }

    var running = false
        private set

    /** When the last message came; a drive ended by silence ended here. */
    var lastHeardMs = 0L
        private set

    /** A message came at [tMs]. */
    fun heard(tMs: Long) {
        lastHeardMs = tMs
    }

    /** A moment with the engine at [rpm], null if not known. */
    fun moment(rpm: Float?): Effect? {
        if (running || (rpm ?: 0f) < runningRpm) return null
        running = true
        return Effect.START
    }

    /** Call often: ends a drive whose car has gone silent. */
    fun silence(tMs: Long): Effect? = if (running && tMs - lastHeardMs > END_MS) end() else null

    /** The app is no longer in front. */
    fun leftFront(): Effect? = end()

    /** Nobody watches any more: the coach is off and no lesson is chosen. */
    fun stop(): Effect? = end()

    private fun end(): Effect? {
        if (!running) return null
        running = false
        return Effect.END
    }

    private companion object {
        const val END_MS = 2_000L
    }
}
