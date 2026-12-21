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

    /** Null until it is clear, which takes about a second. */
    @Volatile var known: Boolean? = null
        private set

    fun hear(id: Int, tMs: Long) {
        if (!isBroadcast(id)) return // another tester is asking; that says nothing about the car
        if (firstAt < 0) firstAt = tMs
        val new = id !in heard.indices || !heard[id].also { heard[id] = true }
        if (new && !missing.remove(id) && id !in profile.ids) strangers = true
        when {
            !strangers && missing.isEmpty() -> known = true
            known != false -> if (known == true || tMs - firstAt >= PATIENCE_MS) known = false
        }
    }

    fun reset() {
        heard.fill(false)
        missing.addAll(profile.ids)
        strangers = false
        firstAt = -1
        known = null
    }

    companion object {
        private const val FIRST_DIAGNOSTIC = 0x700
        private val DIAGNOSTIC = FIRST_DIAGNOSTIC..0x7FF
        private val DIAGNOSTIC_LONG = 0x18DA0000..0x18DBFFFF

        /** Sent by the car itself, and not in a conversation with a tester, which may hold the car's identity. */
        fun isBroadcast(id: Int) = id !in DIAGNOSTIC && id !in DIAGNOSTIC_LONG

        private const val PATIENCE_MS = 2_000L
    }
}
