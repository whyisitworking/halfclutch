package dev.cardiag.car

import java.security.MessageDigest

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

    // 29-bit broadcast ids do not fit in [heard]; a car sends few of them, so a short array is enough
    private val longIds = IntArray(MAX_LONG_IDS)
    private var longCount = 0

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
    }

    fun reset() {
        heard.fill(false)
        missing.addAll(profile.ids)
        strangers = false
        firstAt = -1
        known = null
        longCount = 0
    }

    private fun noteLong(id: Int) {
        if (longCount == MAX_LONG_IDS) return // a bus with more than this is not one we can tell apart by its ids
        for (i in 0 until longCount) if (longIds[i] == id) return
        longIds[longCount++] = id
    }

    /**
     * Names the car by the broadcast ids heard so far (sorted, in hex, joined by '-', SHA-256, first
     * 12 hex digits), so that scans of one car are kept together. Null until [known] is not null.
     * Limit: at most 64 distinct 29-bit ids are counted.
     */
    fun fingerprint(): String? {
        if (known == null) return null
        val ids = buildList { for (i in heard.indices) if (heard[i]) add(i); for (i in 0 until longCount) add(longIds[i]) }
        val text = ids.sorted().joinToString("-") { Integer.toHexString(it) }
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(6).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val FIRST_DIAGNOSTIC = 0x700
        private val DIAGNOSTIC = FIRST_DIAGNOSTIC..0x7FF
        private val DIAGNOSTIC_LONG = 0x18DA0000..0x18DBFFFF

        /** Sent by the car itself, and not in a conversation with a tester, which may hold the car's identity. */
        fun isBroadcast(id: Int) = id !in DIAGNOSTIC && id !in DIAGNOSTIC_LONG

        private const val MAX_LONG_IDS = 64
        private const val PATIENCE_MS = 2_000L
    }
}
