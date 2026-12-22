package dev.cardiag.asking

/** The bytes of hex text, or null if it is not whole bytes of hex digits. */
internal fun unhex(s: String): ByteArray? {
    if (s.length % 2 != 0) return null
    val out = ByteArray(s.length / 2)
    for (i in out.indices) {
        val hi = Character.digit(s[2 * i], 16)
        val lo = Character.digit(s[2 * i + 1], 16)
        if (hi < 0 || lo < 0) return null
        out[i] = (hi * 16 + lo).toByte()
    }
    return out
}
