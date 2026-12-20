package dev.cardiag.car

/**
 * Tells from the types of message alone whether they come from the car in [profile], so that no
 * other car's bytes are ever read as if they did: every type must have come, and no other. Also
 * says which types the recorder page shows. Written by one thread at a time, read by any.
 */
internal class CarCheck(private val profile: CarProfile) {
    private val counts = IntArray(FIRST_DIAGNOSTIC)
    private val missing = profile.ids.toHashSet()
    private var strangers = false
    private var firstAt = -1L

    /** Null until it is clear, which takes about a second. */
    @Volatile var known: Boolean? = null
        private set

    /** The types to show, most frequent first; none until it is clear whose they are. */
    @Volatile var rows: List<Int> = emptyList()
        private set

    fun hear(id: Int, tMs: Long) {
        if (!isBroadcast(id)) return // another tester is asking; that says nothing about the car
        if (firstAt < 0) firstAt = tMs
        val new = id !in counts.indices || counts[id]++ == 0
        if (new && !missing.remove(id) && id !in profile.ids) strangers = true
        when {
            !strangers && missing.isEmpty() -> if (known != true) { known = true; rows = profile.ids }
            known != false -> if (known == true || tMs - firstAt >= PATIENCE_MS) { known = false; rows = mostHeard(tMs - firstAt) }
            new && id in counts.indices && rows.size < MOST_ROWS -> rows = rows + id
        }
    }

    /** As the known car's are ordered: by how often they come, and within that by number. */
    private fun mostHeard(passedMs: Long): List<Int> = counts.indices.filter { counts[it] > 0 }
        .sortedByDescending { counts[it] }.take(MOST_ROWS)
        .sortedWith(compareBy({ id -> PERIODS_MS.count { passedMs / counts[id] > it } }, { it }))

    fun reset() {
        counts.fill(0)
        missing.addAll(profile.ids)
        strangers = false
        firstAt = -1
        known = null
        rows = emptyList()
    }

    companion object {
        /** As many as the approved picture has; more would be too small to read. */
        const val MOST_ROWS = 17

        private const val FIRST_DIAGNOSTIC = 0x700
        private val DIAGNOSTIC = FIRST_DIAGNOSTIC..0x7FF
        private val DIAGNOSTIC_LONG = 0x18DA0000..0x18DBFFFF

        /** Sent by the car itself, and not in a conversation with a tester, which may hold the car's identity. */
        fun isBroadcast(id: Int) = id !in DIAGNOSTIC && id !in DIAGNOSTIC_LONG

        private const val PATIENCE_MS = 2_000L
        private val PERIODS_MS = listOf(15, 35, 75, 150, 350, 750)
    }
}
