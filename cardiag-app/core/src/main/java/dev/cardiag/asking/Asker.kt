package dev.cardiag.asking

/** Where the asker's questions come from and where answers go. [waitMs] is read each time a request is sent. */
interface Questions {
    fun next(): Request?
    fun answered(answer: Answer)
    val waitMs: Int
}

/**
 * Asks one question at a time, at most one every 50 ms, and turns a wait that ran out into NO_REPLY.
 * A request whose id the car has been heard using itself ([heard]) is never sent: it is reported as NO_REPLY
 * with no code. The functional broadcast (0x7DF) is never skipped. A request the board refuses (BEL, [refused]) was
 * not sent either: it is reported at once as NO_REPLY with code [Answer.REFUSED_BY_BOARD].
 * Confined to the board session's reader thread: [heard], [onFrame] and [tick] are all called there. No locks.
 */
class Asker(private val send: (Request) -> Unit, private val now: () -> Long) {
    /** Replacing or clearing this drops a request in flight silently: its answer goes to nobody. */
    var questions: Questions? = null
        set(value) {
            if (value !== field) replies.cancel()
            field = value
        }
    val busy: Boolean get() = replies.pending(now())

    /** Requests sent so far. A request [Questions.next] gave that was reported NO_REPLY without this changing was never sent. */
    var sends = 0
        private set

    private val replies = Replies()
    private val heardIds = HashSet<Int>()
    private val askedIds = HashSet<Int>()
    private val echoesExpected = HashMap<Int, Int>()
    private var current: Request? = null
    private var lastSentAt: Long? = null
    private var waitMs = 0

    /** Requests written to the board that it has not yet taken ("z") or refused (BEL), oldest first. */
    private val unacknowledged = ArrayDeque<Request>()

    /**
     * Every frame the reader sees. The board echoes each request we send once, and the flow control it sends itself
     * (first byte 0x30) on an id we asked; neither is the car's traffic. [data] may be left out for an id alone.
     */
    fun heard(id: Int, data: ByteArray? = null, length: Int = 0) {
        if (id !in 0x700..0x7F7) return
        if (data != null && length >= 1 && data[0] == FLOW_CONTROL && id in askedIds) return
        val e = echoesExpected[id] ?: 0
        if (e > 0) echoesExpected[id] = e - 1 else heardIds.add(id)
    }

    /** The board took the oldest request written to it ("z"). */
    fun accepted() { unacknowledged.removeFirstOrNull() }

    /**
     * The board refused something (BEL). If it was the oldest request written to it and that request is still in flight,
     * it is settled now as never sent, and true is returned; otherwise false (an error the caller counts).
     */
    fun refused(): Boolean {
        val r = unacknowledged.removeFirstOrNull() ?: return false
        // not sent, so no echo of it will come
        echoesExpected[r.to]?.let { if (it > 1) echoesExpected[r.to] = it - 1 else echoesExpected.remove(r.to) }
        val q = questions
        if (r !== current || q == null || !replies.pending(now())) return false
        replies.cancel()
        current = null
        q.answered(Answer(r, Outcome.NO_REPLY, Answer.REFUSED_BY_BOARD, 0, ByteArray(0), now()))
        return true
    }

    fun onFrame(id: Int, data: ByteArray, length: Int) {
        val q = questions ?: return
        // a late reply to an id we asked earlier (the sweep sends the same bytes to every id) is not for the request in flight
        val cur = current
        // during a broadcast, a reply may come from any of the eight reply ids after 0x7DF + 8: only those skip the drop
        val forCurrent = if (cur?.to == BROADCAST) id in BROADCAST + 9..BROADCAST + 16 else id - 8 == cur?.to
        if (cur != null && !forCurrent && (id - 8) in askedIds) return
        replies.feed(now(), id, data, length)?.let { q.answered(it) }
    }

    fun tick() {
        val q = questions ?: return
        val t = now()
        if (replies.pending(t)) {
            replies.expire(t, waitMs)?.let { q.answered(it) }
            if (replies.pending(t)) return
        }
        // spacing is send-to-send
        if (lastSentAt?.let { t - it < SPACING_MS } == true) return
        var skips = 0
        while (skips++ < MAX_SKIPS) {
            val r = q.next() ?: return
            if (r.to != BROADCAST && r.to in heardIds) {
                q.answered(Answer(r, Outcome.NO_REPLY, null, 0, ByteArray(0), t))
                continue
            }
            askedIds.add(r.to)
            echoesExpected[r.to] = (echoesExpected[r.to] ?: 0) + 1
            current = r
            replies.expect(r, t)
            lastSentAt = t
            waitMs = q.waitMs
            sends++
            unacknowledged.addLast(r)
            if (unacknowledged.size > MAX_UNACKNOWLEDGED) unacknowledged.removeFirst()
            send(r)
            return
        }
    }

    private companion object {
        const val SPACING_MS = 50
        const val MAX_SKIPS = 16
        const val BROADCAST = 0x7DF
        const val FLOW_CONTROL: Byte = 0x30
        /** A board that never says "z" or BEL (none should) does not grow this. */
        const val MAX_UNACKNOWLEDGED = 8
    }
}
