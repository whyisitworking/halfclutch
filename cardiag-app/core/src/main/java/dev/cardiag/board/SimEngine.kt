package dev.cardiag.board

/**
 * What a pretend engine computer says about problems (01 01, 03, 07, 0A, 18 00 FF 00) and its road speed (01 0D, standing
 * still), as payloads. With no [problems] 03 and 07 are empty and 18 counts 0, as the real car's were on 2026-12-22. Codes are written as "P0401". As on a
 * real one, a maker's own code (P1…, P3…) is listed by 18 alone. With [silent] it does not answer about problems at all.
 */
class SimEngine(problems: List<String> = emptyList(), private val silent: Boolean = false) {
    private val all = problems.map(::bytesOf)
    private val standard = all.filter { (high, _) -> (high and 0x10) == 0 }

    /** Null for a question that is not about these. An empty reply is silence. */
    fun reply(payload: List<Int>): List<Int>? {
        val said = when (payload) {
            listOf(0x01, 0x0D) -> return listOf(0x41, 0x0D, 0x00)
            listOf(0x01, 0x01) -> listOf(0x41, 0x01, if (standard.isEmpty()) 0 else 0x80 or standard.size, 0x07, 0x65, 0x00)
            listOf(0x03) -> listOf(0x43, standard.size) + standard.flatMap { (high, low) -> listOf(high, low) }
            listOf(0x07) -> listOf(0x47, 0x00)
            listOf(0x0A) -> listOf(0x7F, 0x0A, 0x11)
            listOf(0x18, 0x00, 0xFF, 0x00) -> listOf(0x58, all.size) + all.flatMap { (high, low) -> listOf(high, low, STORED) }
            else -> return null
        }
        return if (silent) emptyList() else said
    }

    private companion object {
        /** KWP2000's status of a code that is stored and present. */
        const val STORED = 0x60

        fun bytesOf(code: String): Pair<Int, Int> {
            require(Regex("[PCBU][0-3][0-9A-F]{3}").matches(code)) { "not a trouble code: $code" }
            val number = code.drop(1).toInt(16)
            return ("PCBU".indexOf(code[0]) shl 6 or (number shr 8)) to (number and 0xFF)
        }
    }
}
