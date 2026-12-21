package dev.cardiag.car

/**
 * Tells from the types of message alone whether they come from the car in [profile], so that no
 * other car's bytes are ever read as if they did: every type must have come, and no other. Written
 * by one thread at a time, read by any.
 */
internal class CarCheck(private val profile: CarProfile) {
    private val heard = BooleanArray(FIRST_DIAGNOSTIC)
    private val missing = profile.ids.toHashSet()
    private var strangers = false
    private var firstAt = -1L

    // Ids from 0x700 up (29-bit ones too) do not fit in [heard]: an open-addressing table, 0 meaning empty.
    // It holds at most MAX_LONG_IDS, a bound that protects memory on a bus that is not a car's.
    private val longIds = IntArray(TABLE)
    private var longCount = 0
    private var latched: Set<Int>? = null

    /** Null until it is clear, which takes about a second. */
    @Volatile var known: Boolean? = null
        private set

    fun hear(id: Int, tMs: Long) {
        if (!isBroadcast(id)) return // another tester is asking; that says nothing about the car
        if (firstAt < 0) firstAt = tMs
        if (id >= FIRST_DIAGNOSTIC) noteLong(id)
        val new = id !in heard.indices || !heard[id].also { heard[id] = true }
        if (new && !missing.remove(id) && id !in profile.ids) strangers = true
        when {
            !strangers && missing.isEmpty() -> known = true
            known != false -> if (known == true || tMs - firstAt >= PATIENCE_MS) known = false
        }
        if (latched == null && known != null && tMs - firstAt >= LATCH_MS) latched = snapshot()
    }

    fun reset() {
        heard.fill(false)
        missing.addAll(profile.ids)
        strangers = false
        firstAt = -1
        known = null
        longIds.fill(0)
        longCount = 0
        latched = null
    }

    private fun noteLong(id: Int) {
        var i = (id * -1640531527) ushr (32 - TABLE_BITS)
        while (longIds[i] != 0) { if (longIds[i] == id) return; i = (i + 1) and (TABLE - 1) }
        if (longCount == MAX_LONG_IDS) return
        longIds[i] = id
        longCount++
    }

    private fun snapshot(): Set<Int> = buildSet {
        for (i in heard.indices) if (heard[i]) add(i)
        for (id in longIds) if (id != 0) add(id)
    }

    /**
     * The broadcast ids of the car, 11-bit and 29-bit: null until [known] is not null and [LATCH_MS] have
     * passed since the first broadcast message; then the same set until [reset], however many more ids come.
     * At most 4,096 ids above 0x6FF are kept.
     */
    fun broadcastIds(): Set<Int>? = latched

    companion object {
        private const val FIRST_DIAGNOSTIC = 0x700
        private val DIAGNOSTIC = FIRST_DIAGNOSTIC..0x7FF
        private val DIAGNOSTIC_LONG = 0x18DA0000..0x18DBFFFF

        /** Sent by the car itself, and not in a conversation with a tester, which may hold the car's identity. */
        fun isBroadcast(id: Int) = id !in DIAGNOSTIC && id !in DIAGNOSTIC_LONG

        /** What a shared drive keeps: the car's own broadcasts, and the diagnostic ids 0x700..0x7FF of what was asked of it (D46). */
        fun isShared(id: Int) = isBroadcast(id) || isAsked(id)

        /** A request, reply or flow control of a conversation with a module (11-bit ids). */
        fun isAsked(id: Int) = id in DIAGNOSTIC

        private const val MAX_LONG_IDS = 4_096
        private const val TABLE_BITS = 13
        private const val TABLE = 1 shl TABLE_BITS
        private const val LATCH_MS = 10_000L
        private const val PATIENCE_MS = 2_000L
    }
}
