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
)

/**
 * Puts the ISO-TP replies to the one request in flight back together, whichever module sent them
 * (a port of `tools/canlog.py`'s Reassembler). Feed it every frame the reader sees; it ignores the rest.
 */
class Replies {
    private var request: Request? = null
    private var startedAt = 0L
    private var waitedUntil = 0L
    private var pleaseWait = false
    private var buf: ByteArray? = null
    private var have = 0
    private var declared = 0
    private var nextSeq = 0
    private var from = -1

    fun expect(request: Request, atMs: Long) {
        this.request = request
        startedAt = atMs
        pleaseWait = false
        clearReply()
    }

    private fun clearReply() { buf = null; have = 0; declared = 0; nextSeq = 0; from = -1 }

    /** Still waiting for the request's answer. */
    fun pending(atMs: Long): Boolean = request != null

    private fun settle(atMs: Long, outcome: Outcome, code: Int?, bytes: ByteArray, declared: Int): Answer {
        val a = Answer(request!!, outcome, code, declared, bytes, atMs)
        request = null
        clearReply()
        return a
    }

    /** Called when the wait may be over: NO_REPLY if nothing came, CUT_SHORT if a long reply stopped. "Please wait" extends the wait to 5,500 ms. */
    fun expire(atMs: Long, waitMs: Int): Answer? {
        if (request == null) return null
        val limit = if (pleaseWait) maxOf(waitMs, PLEASE_WAIT_MS) else waitMs
        if (atMs - startedAt < limit) return null
        val b = buf
        return if (b == null) settle(atMs, Outcome.NO_REPLY, null, ByteArray(0), 0)
        else settle(atMs, Outcome.CUT_SHORT, null, b.copyOf(have), declared)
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
            return settle(atMs, Outcome.OTHER_ID, null, data.copyOfRange(1, 1 + low), low)
        }
        if (from != -1 && id != from) return null // a second module answering the broadcast
        when (kind) {
            0 -> {
                if (low !in 1..n - 1) return null
                val b = data.copyOfRange(1, 1 + low)
                if (low >= 3 && b[0] == NEGATIVE) {
                    val code = b[2].toInt() and 0xFF
                    if (code == WAIT) { pleaseWait = true; return null }
                    return settle(atMs, Outcome.REFUSED, code, b, low)
                }
                return settle(atMs, Outcome.ANSWERED, null, b, low)
            }
            1 -> {
                if (n < 2) return null
                declared = (low shl 8) or (data[1].toInt() and 0xFF)
                buf = ByteArray(maxOf(declared, n - 2))
                val first = data.copyOfRange(2, n)
                first.copyInto(buf!!)
                have = minOf(first.size, declared)
                nextSeq = 1
                from = id
                return null
            }
            2 -> {
                val b = buf ?: return null
                if (low != nextSeq) return settle(atMs, Outcome.GAP, null, b.copyOf(have), declared)
                nextSeq = (nextSeq + 1) and 0x0F
                val take = minOf(n - 1, declared - have)
                data.copyInto(b, have, 1, 1 + take)
                have += take
                if (have >= declared) return settle(atMs, Outcome.ANSWERED, null, b.copyOf(declared), declared).let { done ->
                    if (declared >= 3 && b[0] == NEGATIVE) Answer(done.request, Outcome.REFUSED, b[2].toInt() and 0xFF, declared, done.bytes, atMs) else done
                }
                return null
            }
        }
        return null
    }

    private companion object {
        const val FUNCTIONAL = 0x7DF
        const val PLEASE_WAIT_MS = 5_500
        const val NEGATIVE: Byte = 0x7F
        const val WAIT = 0x78
        val REQUEST_SERVICES = setOf(0x01, 0x02, 0x03, 0x07, 0x09, 0x1A, 0x21, 0x22)
    }
}
