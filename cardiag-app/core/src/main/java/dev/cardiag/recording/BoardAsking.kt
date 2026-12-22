package dev.cardiag.recording

import dev.cardiag.asking.Asker
import dev.cardiag.asking.Questions
import dev.cardiag.board.BoardSession
import java.io.IOException

/**
 * The one owner of the board's asking. It makes the board's one [Asker] when a board is attached and drops it when the
 * board goes; it alone opens the board to ask (`O`) and returns it to listening (`L`); it waits for the board to take
 * `O`; and it feeds the asker every frame ([Asker.heard]) and the board's "z" and BEL. Who asks is decided by [Lane]s,
 * in the order they were [add]ed, the first the most important: a lane holds the board from [open] to [close], and
 * gives it up ([Lane.yielded]) as soon as a lane ahead of it wants it, and only then: no lane may [open] it over a
 * lane ahead, so the first lane is never made to yield. So a lane that yields sends `L`, then the next sends `O`. Everything here runs on the board reader thread. No locks.
 */
internal class BoardAsking(private val now: () -> Long) {
    /** One kind of asking: a scan, a drive's questions. Its calls all come on the reader thread. */
    interface Lane {
        /** Wants the board, or is getting ready to: lanes behind it may not ask. */
        fun wants(): Boolean
        /** Every turn of the reader, in lane order, after a lane that lost its turn has yielded. */
        fun tick()
        fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int)
        fun onStatus(flags: Int)
        /**
         * The board was taken from this lane, for a lane ahead of it: its asker's request in flight is dropped, `L` was
         * sent. Never called on the first lane: nothing is ahead of it.
         */
        fun yielded()
        /** The board has not taken `O` within [NOT_READY_MS] of this lane opening it. */
        fun notReady()
    }

    private val lanes = ArrayList<Lane>()
    private var session: BoardSession? = null
    /** The lane the board is open for; null while it only listens. */
    private var holder: Lane? = null
    /** [Asker.sends] when the board was last opened. */
    private var sendsAtOpen = 0

    /** The board's one asker; null while there is no board. */
    var asker: Asker? = null
        private set

    /** Adds a lane behind those already added. */
    fun add(lane: Lane) { lanes += lane }

    fun attached(session: BoardSession) {
        this.session = session
        asker = Asker(session::send, now)
        holder = null
    }

    /** The board is gone; call after the lanes have let it go. */
    fun detached() {
        holder = null
        asker = null
        session = null
    }

    /** Whether [lane] may take the board now: no lane ahead of it wants it or holds it. */
    fun mayAsk(lane: Lane): Boolean {
        for (l in lanes) {
            if (l === lane) return true
            if (l.wants() || l === holder) return false
        }
        return true
    }

    /**
     * Opens the board to ask for [lane], whose [questions] the asker is given; only when it [mayAsk], so a lane holding
     * it, which is then behind [lane], is first made to yield. False, and nothing done, when a lane ahead wants or holds the
     * board, perhaps only since [lane] last looked; never for the first lane. Throws as [BoardSession.startAsking] does; the board is
     * then not the lane's.
     */
    fun open(lane: Lane, questions: Questions): Boolean {
        if (!mayAsk(lane)) return false
        val s = checkNotNull(session) { "no board" }
        holder?.let { if (it !== lane) yieldFrom(it) }
        s.startAsking()
        holder = lane
        sendsAtOpen = asker?.sends ?: 0
        asker?.questions = questions
        return true
    }

    /** The board listens only again, if it was open for [lane]: the request in flight is dropped. */
    fun close(lane: Lane) {
        if (holder !== lane) return
        holder = null
        asker?.questions = null
        listen()
    }

    /** As [close], but the board stays [lane]'s, to be opened again ([open]). */
    fun listenOnly(lane: Lane) {
        if (holder !== lane) return
        asker?.questions = null
        listen()
    }

    /**
     * Whether requests may be sent now: the board took `O` ([BoardSession.readyToAsk]). Until it does, nothing is sent;
     * after [NOT_READY_MS] the lane holding it is told ([Lane.notReady]).
     */
    fun ready(): Boolean {
        val s = session ?: return false
        if (s.readyToAsk()) return true
        if (s.waitingToAskMs() >= NOT_READY_MS) holder?.notReady()
        return false
    }

    fun tick() {
        val h = holder
        if (h != null && !mayAsk(h)) yieldFrom(h)
        for (l in lanes) l.tick()
    }

    /** Every frame: the asker hears it first, then each lane. */
    fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
        asker?.heard(id, data, length)
        for (l in lanes) l.onFrame(id, data, length, line, lineLength)
    }

    /** The board's flags. A fault told before the lane holding the board has sent anything came from the lane before it. */
    fun onStatus(flags: Int) {
        val own = if (asker?.sends == sendsAtOpen) flags and BoardSession.TX_FAULT.inv() else flags
        for (l in lanes) l.onStatus(own)
    }

    /** "z": the board took a request. */
    fun accepted() { asker?.accepted() }

    /** BEL: true when it settled a request in flight as never sent ([Asker.refused]); otherwise an error to count. */
    fun refused(): Boolean = asker?.refused() == true

    private fun yieldFrom(lane: Lane) {
        close(lane)
        lane.yielded()
    }

    private fun listen() {
        try {
            session?.stopAsking()
        } catch (_: IOException) {
            // the board is gone; it listens only when it comes back
        }
    }

    companion object {
        /** A board that has not taken `O` in this long is not ready to ask. */
        internal const val NOT_READY_MS = 10_000L
    }
}
