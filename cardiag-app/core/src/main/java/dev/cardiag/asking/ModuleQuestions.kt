package dev.cardiag.asking

/**
 * Everything the read-only services can be asked of one module, in order (spec §2): Mode 01 support lists then each
 * listed PID, 02 freeze frames, 03, 07, 09 lists and types, 1A 00..FF, 21 00..FF, then the Mode 22 probe and, only if a probe
 * is answered or refused with a code other than 0x11 (silence or odd replies mean no 22), F100..F1FF and the rest of 0000..FFFF (each id once). A list that is not
 * answered skips the questions that follow from it. Stages fill a small queue lazily, so a replay costs constant time per step.
 */
internal class ModuleQuestions(private val id: Int) {
    private enum class Stage { LISTS_01, PIDS_01, FREEZE, SERVICES, LISTS_09, TYPES_09, MODE_1A, MODE_21, PROBE_22, SWEEP_22, END }

    private var stage = Stage.LISTS_01
    private val queue = ArrayDeque<Request>()
    private val pids01 = BooleanArray(256)
    private val types09 = BooleanArray(256)
    private var list01Answered = false
    private var list09Answered = false
    private var probes = 0
    private var probesShowService = false
    private var sweepAt = 0
    private var pending: Request? = null

    init { queue.add(req(0x01, 0x00)) }

    private fun req(vararg b: Int): Request = Request.of(id, *b)!!

    /** The next request, or null when this module is finished. The same one is returned until it is answered. */
    fun next(): Request? {
        pending?.let { return it }
        while (true) {
            if (queue.isNotEmpty()) return queue.removeFirst().also { pending = it }
            if (stage == Stage.SWEEP_22) return nextSweep()?.also { pending = it } ?: run { stage = Stage.END; null }
            if (stage == Stage.END) return null
            stage = Stage.entries[stage.ordinal + 1]
            fill()
        }
    }

    private fun fill() {
        when (stage) {
            Stage.PIDS_01 -> fillSupported(0x01, pids01)
            Stage.FREEZE -> {
                queue.add(req(0x02, 0x02, 0x00))
                if (list01Answered) for (p in 1..255) if (pids01[p] && p % 0x20 != 0 && p != 0x02) queue.add(req(0x02, p, 0x00))
            }
            Stage.SERVICES -> { queue.add(req(0x03)); queue.add(req(0x07)) }
            Stage.LISTS_09 -> queue.add(req(0x09, 0x00))
            Stage.TYPES_09 -> fillSupported(0x09, types09)
            Stage.MODE_1A -> for (b in 0..255) queue.add(req(0x1A, b))
            Stage.MODE_21 -> for (b in 0..255) queue.add(req(0x21, b))
            Stage.PROBE_22 -> for (p in PROBES) queue.add(req(0x22, p shr 8, p and 0xFF))
            Stage.SWEEP_22 -> if (!probesShowService) stage = Stage.END
            else -> {}
        }
    }

    private fun fillSupported(service: Int, supported: BooleanArray) {
        if (service == 0x01 && !list01Answered || service == 0x09 && !list09Answered) return
        for (p in 1..255) if (supported[p] && p % 0x20 != 0) queue.add(req(service, p))
    }

    /** F100..F1FF first, then everything else, skipping the four probes already asked. */
    private fun nextSweep(): Request? {
        while (sweepAt < SWEEP_SIZE) {
            val k = sweepAt++
            val v = if (k < 256) 0xF100 + k else (k - 256).let { if (it < 0xF100) it else it + 256 }
            if (v in PROBES) continue
            return req(0x22, v shr 8, v and 0xFF)
        }
        return null
    }

    fun answered(a: Answer) {
        val p = pending ?: return
        if (!p.payload.contentEquals(a.request.payload)) return
        pending = null
        val b = a.bytes
        when (p.service) {
            0x01, 0x09 -> {
                val pid = p.payload.getOrElse(1) { 0 }.toInt() and 0xFF
                if (pid % 0x20 == 0) listAnswered(p.service, pid, a)
            }
            0x22 -> if (probes < PROBES.size) {
                probes++
                if (a.outcome == Outcome.ANSWERED || (a.outcome == Outcome.REFUSED && a.code != NOT_SUPPORTED)) probesShowService = true
            }
        }
    }

    /** `41 00 b1 b2 b3 b4`: bit 7 of b1 is PID 01 … bit 0 of b4 is PID 20 (types the same for 09). */
    private fun listAnswered(service: Int, base: Int, a: Answer) {
        if (a.outcome != Outcome.ANSWERED || a.bytes.size < 6) return
        val supported = if (service == 0x01) pids01 else types09
        if (base == 0) { if (service == 0x01) list01Answered = true else list09Answered = true }
        for (i in 0 until 32) {
            val on = (a.bytes[2 + i / 8].toInt() shr (7 - i % 8)) and 1 == 1
            if (on && base + i + 1 <= 0xFF) supported[base + i + 1] = true
        }
        // PID 20 supported: its list is next (01 only goes on to E0; 09 has just the first list)
        if (service == 0x01 && base < 0xE0 && supported[base + 0x20]) queue.add(req(0x01, base + 0x20))
    }

    /** What is still planned for this module, not counting the request in flight. */
    fun remaining(): Int {
        var n = queue.size
        if (stage == Stage.SWEEP_22) n += SWEEP_SIZE - sweepAt - PROBES.count { it - 0xF100 >= sweepAt }
        for (s in Stage.entries) if (s.ordinal > stage.ordinal) n += AHEAD[s] ?: 0
        return n
    }

    companion object {
        /** Questions to plan for a module before anything is known (01 00, 02 02 00, 03, 07, 09 00, 1A, 21, probe). */
        const val BASE = 1 + 1 + 2 + 1 + 256 + 256 + 4
        private val PROBES = listOf(0xF190, 0xF187, 0xF189, 0xF18C)
        private const val NOT_SUPPORTED = 0x11
        private const val SWEEP_SIZE = 65_536
        private val AHEAD = mapOf(Stage.FREEZE to 1, Stage.SERVICES to 2, Stage.LISTS_09 to 1, Stage.MODE_1A to 256, Stage.MODE_21 to 256, Stage.PROBE_22 to 4)
    }
}
