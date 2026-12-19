package dev.cardiag.drive

/** Decides when a drive starts, pauses, continues and ends (design, "Recording a drive"). No clock of its own. */
class DriveLifecycle {
    sealed interface State {
        data object Idle : State
        data class Recording(val sinceMs: Long) : State
        /** The cable is out; the drive waits for it. */
        data class Paused(val sinceMs: Long) : State
    }

    enum class Effect { START, CONTINUE, PAUSE, END }

    var state: State = State.Idle
        private set
    private var lastTraffic = 0L
    private var stoppedAt: Long? = null

    /** The user pressed Record. Soon after an accidental stop, the same drive carries on. */
    fun record(tMs: Long): Effect? {
        if (state != State.Idle) return null
        val stopped = stoppedAt
        begin(tMs)
        return if (stopped != null && tMs - stopped <= PATIENCE_MS) Effect.CONTINUE else Effect.START
    }

    fun stop(tMs: Long): Effect? {
        if (state == State.Idle) return null
        return end().also { stoppedAt = tMs }
    }

    /** The drive could not be written: the next Record starts a new one. */
    fun abandon() {
        end()
    }

    fun traffic(tMs: Long) {
        lastTraffic = tMs
    }

    fun unplugged(tMs: Long): Effect? {
        if (state !is State.Recording) return null
        state = State.Paused(tMs)
        return Effect.PAUSE
    }

    fun plugged(tMs: Long): Effect? {
        val paused = state as? State.Paused ?: return null
        if (tMs - paused.sinceMs > PATIENCE_MS) return end()
        begin(tMs)
        return Effect.CONTINUE
    }

    /** Call often: ends a drive whose car has gone silent or whose cable never came back. */
    fun tick(tMs: Long): Effect? = when (val s = state) {
        State.Idle -> null
        is State.Recording -> if (tMs - lastTraffic >= PATIENCE_MS) end() else null
        is State.Paused -> if (tMs - s.sinceMs > PATIENCE_MS) end() else null
    }

    private fun begin(tMs: Long) {
        state = State.Recording(tMs)
        lastTraffic = tMs
        stoppedAt = null
    }

    private fun end(): Effect {
        state = State.Idle
        stoppedAt = null
        return Effect.END
    }

    private companion object { const val PATIENCE_MS = 60_000L }
}
