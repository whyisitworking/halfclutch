package dev.cardiag.drive

import dev.cardiag.live.RUNNING_RPM

/**
 * Decides when a drive begins by itself (D71): at the first moment the car moves with its engine running, once for each
 * time the engine runs. So a drive that was stopped by hand stays stopped until the engine has been off. No clock of its
 * own. [again] may come from any thread, the rest from one.
 */
internal class MovesOff {
    /** Nothing more is decided until the engine has been off. */
    @Volatile var settled = false
        private set
    private var lastMs = 0L

    /** What the car said at [tMs]: true while it moves and nobody has [settle]d yet what becomes of this drive. */
    fun moves(tMs: Long, rpm: Float?, kmh: Float?): Boolean {
        // a silence this long is another drive, though nobody saw the engine stop
        if (tMs - lastMs > SILENCE_MS || rpm != null && rpm <= RUNNING_RPM) settled = false
        lastMs = tMs
        return !settled && (rpm ?: 0f) > RUNNING_RPM && (kmh ?: 0f) >= MOVES_KMH
    }

    /** This drive is recorded, or was, or the user knows that it is not. */
    fun settle() { settled = true }

    /** The user wants it to be asked anew. */
    fun again() { settled = false }

    private companion object {
        /** More than the car's own jitter while it stands. */
        const val MOVES_KMH = 4f
        /** As long as a drive waits for its cable ([DriveLifecycle]). */
        const val SILENCE_MS = 60_000L
    }
}
