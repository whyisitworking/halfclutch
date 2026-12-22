package dev.cardiag.asking

/**
 * How the one request in flight ended. [replyCame] is the one meaning a scan and a drive give it: something of the asked
 * module's reply came, even a refusal, a reply cut short or one with a gap, or one on another id.
 */
enum class Outcome(val replyCame: Boolean) {
    ANSWERED(true),
    REFUSED(true),
    /** Nothing came in the wait. */
    NO_REPLY(false),
    CUT_SHORT(true),
    GAP(true),
    /** A single frame echoing the request came from an id that is not the asked one's reply id. */
    OTHER_ID(true),
    /**
     * Never put on the bus: the car uses the id itself, so the asker skipped it (code null), or the board refused it
     * (BEL, code [Answer.REFUSED_BY_BOARD]). Kept in a scan's results.csv like any answer, so that a stopped scan resumes
     * exactly where it was; results.csv written before NOT_SENT kept a refused request as NO_REPLY with code -1, which
     * reads back as NOT_SENT ([dev.cardiag.scan.ScanFolder.answerOf]). A skipped request was kept as NO_REPLY with no
     * code, and stays one. Neither an answer, nor a miss for a drive's back-off, nor a module heard.
     */
    NOT_SENT(false),
}

/** What came back. [code] is the negative response code for [Outcome.REFUSED]; [declared] the length the reply announced. */
class Answer(
    val request: Request,
    val outcome: Outcome,
    val code: Int?,
    val declared: Int,
    val bytes: ByteArray,
    val atMs: Long,
    /** The id the reply came from, or -1 when nothing (or not a whole reply) came. */
    val from: Int = -1,
) {
    /**
     * The module does not do that, whenever it is asked. Any other refusal (0x21 busy, 0x22 conditions not correct) says
     * only that it did not answer now.
     */
    val refusedForGood: Boolean get() = outcome == Outcome.REFUSED && code in NEVER

    companion object {
        /** [code] of a [Outcome.NOT_SENT] the board refused (BEL). */
        const val REFUSED_BY_BOARD = -1

        /** Service not supported, sub-function not supported (or its format), request out of range (ISO 14229-1, ISO 14230-3). */
        private val NEVER = setOf(0x11, 0x12, 0x31)
    }
}

/**
 * Puts the ISO-TP replies to the one request in flight back together, whichever module sent them
 * (a port of `tools/canlog.py`'s Reassembler). Feed it every frame the reader sees; it ignores the rest.
 * A reply settles the request only if it answers that request (its service and parameter are echoed), so a late
 * reply to an earlier request is ignored. Not thread-safe: used only on the reader thread (the asker runs in the board session's onTick).
 */
class Replies {
    private var request: Request? = null
    private var startedAt = 0L
    /** When the latest "please wait" (7F xx 78) came, or -1 if none did. */
    private var pleaseWaitAt = -1L
    private var buf: ByteArray? = null
    private var have = 0
    private var declared = 0
    private var nextSeq = 0
    private var from = -1
    /** When the last frame of the reply being put together came. */
    private var lastFrameAt = 0L

    fun expect(request: Request, atMs: Long) {
        this.request = request
        startedAt = atMs
        pleaseWaitAt = -1
        clearReply()
    }

    /** Forget the request in flight without settling it. */
    fun cancel() { request = null; clearReply() }

    private fun clearReply() { buf = null; have = 0; declared = 0; nextSeq = 0; from = -1 }

    /** Still waiting for the request's answer. [atMs] is kept for the brief's signature; the time-out lives in [expire]. */
    fun pending(atMs: Long): Boolean = request != null

    private fun settle(atMs: Long, outcome: Outcome, code: Int?, bytes: ByteArray, declared: Int): Answer {
        val a = Answer(request!!, outcome, code, declared, bytes, atMs, from)
        request = null
        clearReply()
        return a
    }

    /**
     * Called when the wait may be over; the wait is measured from the request start (expect). Result: NO_REPLY if nothing
     * came, CUT_SHORT if a long reply stopped. Each "please wait" also waits [IsoTp.PLEASE_WAIT_MS] from its own frame, so a
     * module that asks for patience again and again is waited for each time, up to [MOST_WAIT_MS] from the request. A long reply still arriving is not cut: once
     * its first frame has come, the wait lasts at least [TRICKLE_MS] past its latest frame.
     */
    fun expire(atMs: Long, waitMs: Int): Answer? {
        if (request == null) return null
        if (atMs - startedAt < waitMs) return null
        if (pleaseWaitAt >= 0 && atMs - pleaseWaitAt < IsoTp.PLEASE_WAIT_MS && atMs - startedAt < MOST_WAIT_MS) return null
        if (buf != null && atMs - lastFrameAt < TRICKLE_MS) return null
        val b = buf
        return if (b == null) settle(atMs, Outcome.NO_REPLY, null, ByteArray(0), 0)
        else settle(atMs, Outcome.CUT_SHORT, null, b.copyOf(have), declared)
    }

    /**
     * The parameter bytes after the service that a reply echoes: 22 has two (the id); 03, 07, 0A (a count of codes,
     * ISO 15031-5) and 18 (KWP2000's number of codes, ISO 14230-3) none; the rest one: 01, 02, 09 and 06 their PID,
     * type or MID, 1A and 21 their local id, 19 its sub-function (ISO 14229-1), and for 19 04 / 19 06 also the 3-byte
     * code, so a late record of one code never settles the request for another.
     */
    private fun echoed(req: Request): ByteArray {
        val p = req.payload
        val n = when (req.service) {
            0x03, 0x07, 0x0A, 0x18 -> 0
            0x22 -> 2
            0x19 -> if (p.size >= 5 && (p[1].toInt() == 0x04 || p[1].toInt() == 0x06)) 4 else 1
            else -> 1
        }
        return p.copyOfRange(1, minOf(p.size, 1 + n))
    }

    /** Whether these first payload bytes answer the request in flight: positive echo, or 7F service code. */
    private fun answers(req: Request, b: ByteArray): Boolean {
        if (b.isEmpty()) return false
        if (b[0] == NEGATIVE) return b.size >= 3 && (b[1].toInt() and 0xFF) == req.service
        if ((b[0].toInt() and 0xFF) != req.service + 0x40) return false
        val e = echoed(req)
        return b.size >= 1 + e.size && e.indices.all { b[1 + it] == e[it] }
    }

    fun feed(atMs: Long, id: Int, data: ByteArray, length: Int): Answer? {
        val req = request ?: return null
        val n = minOf(length, data.size)
        if (n < 1 || id !in 0x700..0x7FF || id == req.to) return null
        val kind = (data[0].toInt() and 0xFF) shr 4
        val low = data[0].toInt() and 0x0F
        val isReply = if (req.to == IsoTp.FUNCTIONAL) id in IsoTp.BROADCAST_REPLIES else id == req.to + IsoTp.REPLY_OFFSET
        if (!isReply) {
            // another module's single frame that is not itself a request
            val looksLikeRequest = kind == 0 && n >= 2 && (data[1].toInt() and 0xFF) in REQUEST_SERVICES
            if (kind != 0 || looksLikeRequest || low !in 1..n - 1) return null
            val b = data.copyOfRange(1, 1 + low)
            if (!answers(req, b)) return null // a late reply to some other question
            from = id
            return settle(atMs, Outcome.OTHER_ID, null, b, low)
        }
        if (from != -1 && id != from) return null // a second module answering the broadcast
        when (kind) {
            0 -> {
                if (low !in 1..n - 1) return null
                val b = data.copyOfRange(1, 1 + low)
                if (!answers(req, b)) return null
                from = id
                return finish(req, atMs, b, low)
            }
            1 -> {
                if (n < 2) return null
                val d = (low shl 8) or (data[1].toInt() and 0xFF)
                if (d < 8) return null
                val first = data.copyOfRange(2, n)
                if (!answers(req, first)) return null
                declared = d
                buf = ByteArray(d)
                first.copyInto(buf!!, 0, 0, minOf(first.size, d))
                have = minOf(first.size, d)
                nextSeq = 1
                from = id
                lastFrameAt = atMs
                return null
            }
            2 -> {
                val b = buf ?: return null
                if (low != nextSeq) return settle(atMs, Outcome.GAP, null, b.copyOf(have), declared)
                nextSeq = (nextSeq + 1) and 0x0F
                lastFrameAt = atMs
                val take = minOf(n - 1, declared - have)
                data.copyInto(b, have, 1, 1 + take)
                have += take
                return if (have >= declared) finish(req, atMs, b, declared) else null
            }
        }
        return null
    }

    /** Settles once: a "please wait" keeps waiting, a negative response is REFUSED, anything else ANSWERED. */
    private fun finish(req: Request, atMs: Long, b: ByteArray, declared: Int): Answer? {
        if (b[0] == NEGATIVE) {
            val code = b[2].toInt() and 0xFF
            if (code == WAIT) { pleaseWaitAt = atMs; clearReply(); return null }
            return settle(atMs, Outcome.REFUSED, code, b, declared)
        }
        return settle(atMs, Outcome.ANSWERED, null, b, declared)
    }

    private companion object {
        /** "Please wait" again and again is given up this long after the request. */
        const val MOST_WAIT_MS = 30_000
        /** A long reply whose frames keep coming this often is still arriving. */
        const val TRICKLE_MS = 300
        const val NEGATIVE: Byte = 0x7F
        const val WAIT = 0x78
        val REQUEST_SERVICES = Request.READ_ONLY
    }
}
