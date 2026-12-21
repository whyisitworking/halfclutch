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
 * with no code. The functional broadcast (0x7DF) is never skipped.
 * Confined to the board session's reader thread: [heard], [onFrame] and [tick] are all called there. No locks.
 */
class Asker(private val send: (Request) -> Unit, private val now: () -> Long) {
    var questions: Questions? = null
    val busy: Boolean get() = replies.pending(now())

    private val replies = Replies()
    private val heardIds = HashSet<Int>()
    private val askedIds = HashSet<Int>()
    private var lastSentAt: Long? = null
    private var waitMs = 0

    /** Every frame id the reader sees. Ids we have asked on are our own echo, not the car's traffic. */
    fun heard(id: Int) {
        if (id in 0x700..0x7F7 && id !in askedIds) heardIds.add(id)
    }

    fun onFrame(id: Int, data: ByteArray, length: Int) {
        val q = questions ?: return
        replies.feed(now(), id, data, length)?.let { q.answered(it) }
    }

    fun tick() {
        val q = questions ?: return
        val t = now()
        if (replies.pending(t)) {
            replies.expire(t, waitMs)?.let { q.answered(it) }
            if (replies.pending(t)) return
        }
        if (lastSentAt?.let { t - it < SPACING_MS } == true) return
        while (true) {
            val r = q.next() ?: return
            if (r.to != BROADCAST && r.to in heardIds) {
                q.answered(Answer(r, Outcome.NO_REPLY, null, 0, ByteArray(0), t))
                continue
            }
            askedIds.add(r.to)
            replies.expect(r, t)
            lastSentAt = t
            waitMs = q.waitMs
            send(r)
            return
        }
    }

    private companion object {
        const val SPACING_MS = 50
        const val BROADCAST = 0x7DF
    }
}
