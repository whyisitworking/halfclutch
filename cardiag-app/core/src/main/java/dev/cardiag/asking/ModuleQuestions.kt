package dev.cardiag.asking

/**
 * Everything the read-only services can be asked of one module, in order (spec §2): Mode 01 support lists then each
 * listed PID, 02 freeze frames, 03, 07, 09 lists and types, 1A 00..FF, 21 00..FF, then D52's trouble-code services: 06
 * support lists then each listed MID, 0A, 18 00 FF 00 and 18 02 FF 00, 19 01 FF, 19 02 FF, 19 0A and 19 03, then for each
 * code in the 19 02 reply (at most [MAX_CODES]) 19 04 and 19 06 with record FF. Last, the Mode 22 probe: a probe answered
 * or refused with a code other than 0x11 (silence or odd replies mean no 22) makes the module one that [takesMode22],
 * unless it refuses everything alike: then the refusal says nothing about Mode 22 (D67). Its
 * 0000..FFFF sweep is not asked here: it is the optional long sweep (D54, [LongSweep]).
 * A list that is not answered skips the questions that follow from it. Stages fill a small queue lazily, so a replay costs constant time per step.
 */
internal class ModuleQuestions(private val id: Int) {
    private enum class Stage {
        LISTS_01, PIDS_01, FREEZE, SERVICES, LISTS_09, TYPES_09, MODE_1A, MODE_21,
        LISTS_06, MIDS_06, PERMANENT_0A, CODES_18, CODES_19, RECORDS_19, PROBE_22, END,
    }

    private var stage = Stage.LISTS_01
    private val queue = ArrayDeque<Request>()
    private val pids01 = BooleanArray(256)
    private val types09 = BooleanArray(256)
    private val mids06 = BooleanArray(256)
    private var list01Answered = false
    private var list09Answered = false
    private var list06Answered = false
    /** The codes of the 19 02 reply, 3 bytes each, in reply order, each once; null if 19 02 was not answered. */
    private var codes19: List<Int>? = null
    private var probes = 0
    private var probeAnswered = false
    /** The codes the probes were refused with. */
    private val probeCodes = mutableSetOf<Int>()
    /** The other services: those that answered anything, those that refused anything, and the codes they refused with. */
    private val answeredServices = mutableSetOf<Int>()
    private val refusedServices = mutableSetOf<Int>()
    private val otherCodes = mutableSetOf<Int>()
    private var pending: Request? = null

    /** A Mode 22 probe was answered, or refused with a code other than 0x11 that means something: the long sweep may ask it (D54, D67). */
    val takesMode22: Boolean get() = probeAnswered || (probeCodes.any { it != NOT_SUPPORTED } && !refusesAlike)

    /**
     * One and the same code for the probes and for every refusal of the other services, at least [ALIKE_SERVICES] of
     * them, with at most one service that ever answered: a module on a real car refused with 0x22 whatever it was asked,
     * but for one answer (D67). Silence counts neither way.
     */
    private val refusesAlike: Boolean
        get() = probeCodes.size == 1 && otherCodes == probeCodes && refusedServices.size >= ALIKE_SERVICES && answeredServices.size <= 1

    /** How many of this module's questions have their answer. */
    var asked = 0
        private set

    /** The service being asked now: of the question in flight, or the last one asked; null before any. */
    val asking: Int? get() = pending?.service ?: lastService
    private var lastService: Int? = null

    init { queue.add(req(0x01, 0x00)) }

    private fun req(vararg b: Int): Request = Request.of(id, *b)!!

    /** The next request, or null when this module is finished. The same one is returned until it is answered. */
    fun next(): Request? {
        pending?.let { return it }
        while (true) {
            if (queue.isNotEmpty()) return queue.removeFirst().also { pending = it; lastService = it.service }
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
            Stage.LISTS_06 -> queue.add(req(0x06, 0x00))
            Stage.MIDS_06 -> fillSupported(0x06, mids06)
            Stage.PERMANENT_0A -> queue.add(req(0x0A))
            Stage.CODES_18 -> for (status in STATUSES_18) queue.add(req(0x18, status, 0xFF, 0x00))
            Stage.CODES_19 -> { queue.add(req(0x19, 0x01, 0xFF)); queue.add(req(0x19, 0x02, 0xFF)); queue.add(req(0x19, 0x0A)); queue.add(req(0x19, 0x03)) }
            Stage.RECORDS_19 -> codes19?.forEach { c ->
                queue.add(req(0x19, 0x04, c shr 16, (c shr 8) and 0xFF, c and 0xFF, 0xFF))
                queue.add(req(0x19, 0x06, c shr 16, (c shr 8) and 0xFF, c and 0xFF, 0xFF))
            }
            else -> {}
        }
    }

    private fun fillSupported(service: Int, supported: BooleanArray) {
        if (service == 0x01 && !list01Answered || service == 0x09 && !list09Answered || service == 0x06 && !list06Answered) return
        for (p in 1..255) if (supported[p] && p % 0x20 != 0) queue.add(req(service, p))
    }

    fun answered(a: Answer) {
        val p = pending ?: return
        if (!p.payload.contentEquals(a.request.payload)) return
        pending = null
        asked++
        if (p.service != 0x22) when (a.outcome) {
            Outcome.ANSWERED -> answeredServices += p.service
            Outcome.REFUSED -> { refusedServices += p.service; a.code?.let { otherCodes += it } }
            else -> {}
        }
        when (p.service) {
            0x01, 0x09, 0x06 -> {
                val pid = p.payload.getOrElse(1) { 0 }.toInt() and 0xFF
                if (pid % 0x20 == 0) listAnswered(p.service, pid, a)
            }
            0x19 -> if ((p.payload[1].toInt() and 0xFF) == 0x02) codes19 = codesOf(a)
            0x22 -> if (probes < PROBES.size) {
                probes++
                if (a.outcome == Outcome.ANSWERED) probeAnswered = true
                if (a.outcome == Outcome.REFUSED) a.code?.let { probeCodes += it }
            }
        }
    }

    /** `41 00 b1 b2 b3 b4`: bit 7 of b1 is PID 01 … bit 0 of b4 is PID 20 (types the same for 09, MIDs for 06: `46 00 …`). */
    private fun listAnswered(service: Int, base: Int, a: Answer) {
        if (a.outcome != Outcome.ANSWERED || a.bytes.size < 6) return
        val supported = when (service) { 0x01 -> pids01; 0x09 -> types09; else -> mids06 }
        if (base == 0) when (service) { 0x01 -> list01Answered = true; 0x09 -> list09Answered = true; else -> list06Answered = true }
        for (i in 0 until 32) {
            val on = (a.bytes[2 + i / 8].toInt() shr (7 - i % 8)) and 1 == 1
            if (on && base + i + 1 <= 0xFF) supported[base + i + 1] = true
        }
        // PID 20 supported: its list is next, on to E0
        if (base < 0xE0 && supported[base + 0x20]) queue.add(req(service, base + 0x20))
    }

    /**
     * `59 02 <availability mask>` then records of a 3-byte code and its status byte (ISO 14229-1). Each code once, in
     * reply order, at most [MAX_CODES]; a record cut short is left out. Null when 19 02 was not answered.
     */
    private fun codesOf(a: Answer): List<Int>? {
        if (a.outcome != Outcome.ANSWERED) return null
        val b = a.bytes
        val codes = LinkedHashSet<Int>()
        var i = 3
        while (i + 3 < b.size && codes.size < MAX_CODES) {
            codes += ((b[i].toInt() and 0xFF) shl 16) or ((b[i + 1].toInt() and 0xFF) shl 8) or (b[i + 2].toInt() and 0xFF)
            i += 4
        }
        return codes.toList()
    }

    /** What is still planned for this module, not counting the request in flight. */
    fun remaining(): Int {
        var n = queue.size
        for (s in Stage.entries) if (s.ordinal > stage.ordinal) n += AHEAD[s] ?: 0
        return n
    }

    companion object {
        /** Questions to plan for a module before anything is known (01 00, 02 02 00, 03, 07, 09 00, 1A, 21; D52: 06 00, 0A, 18 ×2, 19 ×4; the 22 probe). */
        const val BASE = 1 + 1 + 2 + 1 + 256 + 256 + 4 + 1 + 1 + 2 + 4
        /** At most this many codes of a 19 02 reply are asked about (D52). */
        const val MAX_CODES = 32
        /** 18's status byte: 00 (every code the module has) and 02 (stored ones), over all groups FF00 (D52). */
        private val STATUSES_18 = listOf(0x00, 0x02)
        internal val PROBES = listOf(0xF190, 0xF187, 0xF189, 0xF18C)
        private const val NOT_SUPPORTED = 0x11
        /** This many services besides 22 must have refused before a module can be said to refuse everything alike. */
        private const val ALIKE_SERVICES = 3
        private val AHEAD = mapOf(
            Stage.FREEZE to 1, Stage.SERVICES to 2, Stage.LISTS_09 to 1, Stage.MODE_1A to 256, Stage.MODE_21 to 256, Stage.PROBE_22 to 4,
            Stage.LISTS_06 to 1, Stage.PERMANENT_0A to 1, Stage.CODES_18 to 2, Stage.CODES_19 to 4,
        )
    }
}
