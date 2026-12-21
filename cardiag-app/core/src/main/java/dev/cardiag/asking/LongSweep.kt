package dev.cardiag.asking

/**
 * The optional long sweep (D54): every Mode 22 id of each module that took the probe ([ModuleQuestions.takesMode22]),
 * module by module, F100..F1FF first, then the rest of 0000..FFFF, skipping the four probes already asked. It is asked
 * only when the user starts it, after the scan's own steps. Read-only: every request is built with [Request.of].
 */
internal class LongSweep(val modules: List<Int>) {
    private var moduleAt = 0
    private var k = 0

    /** The next id to ask, in order; null when every module is swept. Each call moves on. */
    fun next(): Request? {
        while (moduleAt < modules.size) {
            if (k >= IDS) { moduleAt++; k = 0; continue }
            val at = k++
            val v = if (at < 256) 0xF100 + at else (at - 256).let { if (it < 0xF100) it else it + 256 }
            if (v in ModuleQuestions.PROBES) continue
            return Request.of(modules[moduleAt], 0x22, v shr 8, v and 0xFF)!!
        }
        return null
    }

    /** The module being swept, or null when done. */
    val module: Int? get() = modules.getOrNull(moduleAt)

    companion object {
        private const val IDS = 65_536
        /** Questions per module: every id but the four probes. */
        const val PER_MODULE = IDS - 4
    }
}
