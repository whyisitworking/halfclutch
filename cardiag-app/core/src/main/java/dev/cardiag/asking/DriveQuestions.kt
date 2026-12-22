package dev.cardiag.asking

import java.util.IdentityHashMap

/**
 * What a drive asks the car (design §3), made from the newest scans of the car, one per engine state: every Mode 21
 * and 22 block that answered, except the identification blocks (22 F180–F19F) and any block whose reply held the VIN
 * (or [VinMask.MIN_RUN]+ characters of it); and every Mode 01 PID that answered, except the support lists. Never
 * 02, 03, 06, 07, 09, 0A, 18, 19 or 1A (D52). Round-robin, one request at a time: a block whose bytes were identical in every scan that had it
 * (two at least) is probably fixed and is asked one round in ten; Mode 01 PIDs every round. A request that has had no
 * reply at all (not even one cut short) in this drive is dropped after [DROP_AFTER] misses, and one never sent at once. Not thread-safe: the reader thread's alone.
 */
class DriveQuestions(scans: List<List<Answer>>) : Questions {
    private class Entry(val request: Request, val rare: Boolean) {
        var misses = 0
        var answeredOnce = false
    }

    private val entries = ArrayList<Entry>()
    private val byRequest = IdentityHashMap<Request, Entry>()
    private var round = 0
    private var at = 0

    init {
        val replies = LinkedHashMap<String, MutableList<ByteArray>>()
        val requests = HashMap<String, Request>()
        val withVin = HashSet<String>()
        for (scan in scans) {
            val vin = VinMask.find(scan)
            val inScan = HashMap<String, ByteArray>()
            for (a in scan) {
                if (a.outcome != Outcome.ANSWERED || !mayAsk(a.request)) continue
                val key = keyOf(a.request)
                if (vin != null && holds(a.bytes, vin)) { withVin += key; continue }
                requests.getOrPut(key) { a.request }
                inScan[key] = a.bytes
                replies.getOrPut(key) { ArrayList() }
            }
            for ((key, bytes) in inScan) replies.getValue(key).add(bytes)
        }
        for ((key, seen) in replies) {
            if (key in withVin) continue
            val r = requests.getValue(key)
            val fixed = r.service != PIDS && seen.size >= 2 && seen.all { it.contentEquals(seen[0]) }
            Entry(r, fixed).also { entries += it; byRequest[r] = it }
        }
    }

    /** Nothing to ask. */
    val isEmpty: Boolean get() = entries.isEmpty()

    override val waitMs: Int get() = WAIT_MS

    override fun next(): Request? {
        // all fixed: nine rounds in ten are empty
        var looked = 0
        val most = entries.size * RARE_EVERY + 1
        while (entries.isNotEmpty() && looked++ < most) {
            if (at >= entries.size) { at = 0; round++ }
            val e = entries[at++]
            if (e.rare && round % RARE_EVERY != 0) continue
            return e.request
        }
        return null
    }

    override fun answered(answer: Answer) {
        val e = byRequest[answer.request] ?: return
        when {
            // a reply that stopped part-way still came: the module answers that request
            answer.outcome.replyCame -> { e.answeredOnce = true; e.misses = 0 }
            // never sent: the car uses that id itself, or the board refuses it; it would never be sent
            answer.outcome == Outcome.NOT_SENT -> drop(answer.request)
            !e.answeredOnce && ++e.misses >= DROP_AFTER -> drop(answer.request)
        }
    }

    /** Never asked again in this drive. */
    fun drop(request: Request) {
        val e = byRequest.remove(request) ?: return
        val i = entries.indexOf(e)
        entries.removeAt(i)
        if (i < at) at--
    }

    companion object {
        private const val PIDS = 0x01
        private const val BLOCKS = 0x21
        private const val IDS = 0x22
        private val IDENTIFICATION = 0xF180..0xF19F
        /** A probably fixed block is asked one round in this many. */
        const val RARE_EVERY = 10
        /** Misses after which a request that never answered in this drive is dropped. */
        const val DROP_AFTER = 3
        /** How long a reply may take, as in a scan; a "please wait", or a long reply still arriving, extends it (Replies). */
        const val WAIT_MS = 1_500

        /** Whether a request may be asked during a drive at all (design §3). */
        fun mayAsk(r: Request): Boolean {
            if (r.to == FUNCTIONAL) return false
            val p = r.payload
            return when (r.service) {
                PIDS -> p.size == 2 && (p[1].toInt() and 0xFF) % 0x20 != 0
                BLOCKS -> p.size == 2
                IDS -> p.size == 3 && ((p[1].toInt() and 0xFF) shl 8 or (p[2].toInt() and 0xFF)) !in IDENTIFICATION
                else -> false
            }
        }

        /**
         * What a drive needs kept of a scan's answers: the answered rows it could ask, and the reply that names the VIN
         * (so that blocks holding it are left out). The rest of a long scan need not be held.
         */
        fun keep(a: Answer): Boolean = a.outcome == Outcome.ANSWERED && (mayAsk(a.request) || VinMask.vinOf(a) != null)

        private const val FUNCTIONAL = 0x7DF

        private fun keyOf(r: Request) = "%03X:".format(r.to) + r.payload.joinToString("") { "%02X".format(it) }

        private fun holds(bytes: ByteArray, vin: ByteArray): Boolean {
            val hit = BooleanArray(bytes.size)
            VinMask.runs(bytes, bytes.size, vin, hit)
            return hit.any { it }
        }
    }
}
