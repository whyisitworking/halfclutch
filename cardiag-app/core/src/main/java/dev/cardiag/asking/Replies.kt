package dev.cardiag.asking

/** How the one request in flight ended. */
enum class Outcome { ANSWERED, REFUSED, NO_REPLY, CUT_SHORT, GAP, OTHER_ID }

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
    companion object {
        /** [code] of a NO_REPLY the board refused (BEL): the request was never sent. */
        const val REFUSED_BY_BOARD = -1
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
    private var pleaseWait = false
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
        pleaseWait = false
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
     * came, CUT_SHORT if a long reply stopped. "Please wait" extends the wait to 5,500 ms. A long reply still arriving is
     * not cut: once its first frame has come, the wait lasts at least [TRICKLE_MS] past its latest frame.
     */
    fun expire(atMs: Long, waitMs: Int): Answer? {
        if (request == null) return null
        val limit = if (pleaseWait) maxOf(waitMs, PLEASE_WAIT_MS) else waitMs
        if (atMs - startedAt < limit) return null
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
        val isReply = if (req.to == FUNCTIONAL) id in FUNCTIONAL + 9..FUNCTIONAL + 16 else id == req.to + 8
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
            if (code == WAIT) { pleaseWait = true; clearReply(); return null }
            return settle(atMs, Outcome.REFUSED, code, b, declared)
        }
        return settle(atMs, Outcome.ANSWERED, null, b, declared)
    }

    private companion object {
        const val FUNCTIONAL = 0x7DF
        const val PLEASE_WAIT_MS = 5_500
        /** A long reply whose frames keep coming this often is still arriving. */
        const val TRICKLE_MS = 300
        const val NEGATIVE: Byte = 0x7F
        const val WAIT = 0x78
        val REQUEST_SERVICES = Request.READ_ONLY
    }
}
