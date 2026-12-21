package dev.cardiag.asking

/**
 * One read-only request to a module, as an ISO-TP single frame (D2). The only way to make one is [of],
 * which refuses every service outside the read-only set and every id outside the module request range,
 * so nothing that could change the car can be built. The board's own guard checks the same again.
 */
class Request private constructor(val to: Int, private val bytes: ByteArray) {
    /** A copy: the request itself cannot be changed once made. */
    val payload: ByteArray get() = bytes.clone()

    private val line: String = buildLine()

    /** The first payload byte: the service. */
    val service: Int get() = bytes[0].toInt() and 0xFF

    /** The line the board takes: `t`, id, 8, then the single frame padded with zeros to 8 bytes. */
    fun slcan(): String = line

    private fun buildLine(): String {
        val payload = bytes
        val sb = StringBuilder(21).append('t').append("%03X".format(to)).append('8')
        sb.append("%02X".format(payload.size))
        payload.forEach { sb.append("%02X".format(it.toInt() and 0xFF)) }
        repeat(7 - payload.size) { sb.append("00") }
        return sb.toString()
    }

    override fun toString() = slcan()

    companion object {
        /** Services that only read (D2): 01 02 03 07 09 1A 21 22. */
        private val READ_ONLY = setOf(0x01, 0x02, 0x03, 0x07, 0x09, 0x1A, 0x21, 0x22)

        /** The request ids a module can be asked on, and the functional broadcast. */
        private val MODULE_IDS = 0x700..0x7F7
        private const val BROADCAST = 0x7DF

        /** Null for anything the app may never send. It does not know which ids the car uses itself; the asker checks. */
        fun of(to: Int, vararg bytes: Int): Request? {
            if (to !in MODULE_IDS && to != BROADCAST) return null
            if (bytes.size !in 1..7 || bytes.any { it !in 0..255 }) return null
            if (bytes[0] !in READ_ONLY) return null
            return Request(to, ByteArray(bytes.size) { bytes[it].toByte() })
        }
    }
}
