package dev.cardiag.live

/** A flag on the paper. [byYou] marks are solid, the app's own are outlined. */
class Flag(val tMs: Long, val label: String, val byYou: Boolean)

/** Adds "Fully warm" to the user's marks. Asked for on every frame, so a new list is made only when something changed. */
internal class WarmthFlag {
    private class Both(val marks: List<Flag>, val warmAtMs: Long) { val all = marks + Flag(warmAtMs, "Fully warm", byYou = false) }
    private var kept: Both? = null

    fun beside(marks: List<Flag>, warmAtMs: Long?): List<Flag> {
        if (warmAtMs == null) return marks
        val both = kept?.takeIf { it.marks === marks && it.warmAtMs == warmAtMs } ?: Both(marks, warmAtMs).also { kept = it }
        return both.all
    }
}

/** How a moment the user marked stands on the paper. */
internal fun markedByYou(tMs: Long) = Flag(tMs, "Felt off", byYou = true)
