package dev.cardiag.live

/** A flag on the paper. The user's marks are solid and say nothing; the app's own are outlined and have a [label]. */
class Flag(val tMs: Long, val label: String? = null) {
    val byYou get() = label == null
}

/** Adds "Fully warm" to the user's marks. Asked for on every frame, so a new list is made only when something changed. */
internal class WarmthFlag {
    private class Both(val marks: List<Flag>, val warmAtMs: Long) { val all = marks + Flag(warmAtMs, "Fully warm") }
    private var kept: Both? = null

    fun beside(marks: List<Flag>, warmAtMs: Long?): List<Flag> {
        if (warmAtMs == null) return marks
        val both = kept?.takeIf { it.marks === marks && it.warmAtMs == warmAtMs } ?: Both(marks, warmAtMs).also { kept = it }
        return both.all
    }
}

/** How a moment the user marked stands on the paper. */
internal fun markedByYou(tMs: Long) = Flag(tMs)
