package dev.cardiag.drive

/** Where the messages of a drive come from. A demo and a real drive are never joined. */
enum class Source { BOARD, DEMO }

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
    /** When the last drive really ended: at the press, at the last message, or when the cable was pulled. */
    var endedAtMs = 0L
        private set
    private var lastTraffic = 0L
    private var stoppedAt: Long? = null
    private var source = Source.BOARD

    /** A drive begins. When the user pressed Record soon after an accidental stop, the same drive carries on; one that begins by itself is [anew]. */
    fun record(from: Source, tMs: Long, anew: Boolean = false): Effect? {
        if (state != State.Idle) return null
        val stopped = stoppedAt
        val same = from == source
        source = from
        begin(tMs)
        return if (!anew && same && stopped != null && tMs - stopped <= PATIENCE_MS) Effect.CONTINUE else Effect.START
    }

    fun stop(tMs: Long): Effect? {
        val before = state
        if (before == State.Idle) return null
        return end(if (before is State.Paused) before.sinceMs else tMs).also { stoppedAt = tMs }
    }

    /** The drive could not be written: the next Record starts a new one. */
    fun abandon() {
        state = State.Idle
        stoppedAt = null
    }

    fun traffic(tMs: Long) {
        lastTraffic = tMs
    }

    fun unplugged(tMs: Long): Effect? {
        if (state !is State.Recording) return null
        state = State.Paused(tMs)
        return Effect.PAUSE
    }

    fun plugged(from: Source, tMs: Long): Effect? {
        val paused = state as? State.Paused ?: return null
        if (from != source || tMs - paused.sinceMs > PATIENCE_MS) return end(paused.sinceMs)
        begin(tMs)
        return Effect.CONTINUE
    }

    /** Call often: ends a drive whose car has gone silent or whose cable never came back. */
    fun tick(tMs: Long): Effect? = when (val s = state) {
        State.Idle -> null
        is State.Recording -> if (tMs - lastTraffic >= PATIENCE_MS) end(lastTraffic) else null
        is State.Paused -> if (tMs - s.sinceMs > PATIENCE_MS) end(s.sinceMs) else null
    }

    private fun begin(tMs: Long) {
        state = State.Recording(tMs)
        lastTraffic = tMs
        stoppedAt = null
    }

    private fun end(atMs: Long): Effect {
        endedAtMs = atMs
        state = State.Idle
        stoppedAt = null
        return Effect.END
    }

    internal companion object { const val PATIENCE_MS = 60_000L }
}
