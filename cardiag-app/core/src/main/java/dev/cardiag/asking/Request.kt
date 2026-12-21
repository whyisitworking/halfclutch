package dev.cardiag.asking

/**
 * One read-only request to a module, as an ISO-TP single frame (D2). The only way to make one is [of],
 * which refuses every service outside the read-only set and every id outside the module request range,
 * so nothing that could change the car can be built. The board's own guard checks the same again.
 */
class Request private constructor(val to: Int, private val bytes: ByteArray) {
    /** A copy: the request itself cannot be changed once made. */
    val payload: ByteArray get() = bytes.clone()

    /** Made when first sent: a scan's results.csv rebuilds many requests that are never sent. */
    private val line: String by lazy(LazyThreadSafetyMode.PUBLICATION) { buildLine() }

    /** The first payload byte: the service. */
    val service: Int get() = bytes[0].toInt() and 0xFF

    /** The line the board takes: `t`, id, 8, then the single frame padded with zeros to 8 bytes. */
    fun slcan(): String = line

    private fun buildLine(): String {
        val sb = StringBuilder(21).append('t').hex(to, 3).append('8').hex(bytes.size, 2)
        bytes.forEach { sb.hex(it.toInt() and 0xFF, 2) }
        repeat(7 - bytes.size) { sb.append("00") }
        return sb.toString()
    }

    private fun StringBuilder.hex(value: Int, digits: Int): StringBuilder {
        for (shift in 4 * (digits - 1) downTo 0 step 4) append(HEX[(value shr shift) and 0xF])
        return this
    }

    override fun toString() = slcan()

    companion object {
        /**
         * Services that only read: 01 02 03 07 09 1A 21 22 (D2) and 06 0A 18 19 (D52). 14 (clear codes) and everything
         * else is refused. firmware/core/guard.c and tools/canlog.py hold the same list.
         */
        internal val READ_ONLY: Set<Int> = setOf(0x01, 0x02, 0x03, 0x06, 0x07, 0x09, 0x0A, 0x18, 0x19, 0x1A, 0x21, 0x22)

        /** The request ids a module can be asked on, and the functional broadcast. */
        private val MODULE_IDS = 0x700..0x7F7
        private const val BROADCAST = 0x7DF
        private const val HEX = "0123456789ABCDEF"

        /** Null for anything the app may never send. It does not know which ids the car uses itself; the asker checks. */
        fun of(to: Int, vararg bytes: Int): Request? {
            if (to !in MODULE_IDS && to != BROADCAST) return null
            if (bytes.size !in 1..7 || bytes.any { it !in 0..255 }) return null
            if (bytes[0] !in READ_ONLY) return null
            return Request(to, ByteArray(bytes.size) { bytes[it].toByte() })
        }
    }
}
