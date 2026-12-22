package dev.cardiag.coach

/** What one rule came to over a drive: its chances, its findings, and its figures, if it has any. */
data class RuleTally(val rule: Rule, val chances: Int, val found: Int, val evidence: Map<String, Float>) {
    val lessonOnly get() = rule.lessonOnly
}

/**
 * What a coach drive came to, built once as it ends: when the car went quiet ([endedAtMs]), how long the engine ran,
 * the drive in a few words, what was said and when, and a tally per rule, lesson-only ones included. The summary
 * ([summarise]) and a lesson's review ([review]) are two views of it.
 */
data class DriveOutcome(
    val endedAtMs: Long,
    val runningMs: Long,
    val description: String,
    val said: List<Pair<Utterance, Long>>,
    val tallies: List<RuleTally>,
) {
    companion object {
        /** From this drive's [detectors] and what was [said]; [kmh] is one road speed a second. Copies all it keeps. */
        fun of(detectors: List<Detector>, said: List<Pair<Utterance, Long>>, runningMs: Long, kmh: FloatArray, endedAtMs: Long) = DriveOutcome(
            endedAtMs, runningMs, describe(runningMs, kmh), said.toList(),
            detectors.map { RuleTally(it.rule, it.chances, it.found, it.evidence.toMap()) },
        )
    }
}

/** The drives of one trip put together: how long the engine ran, and how often each habit that can be compared showed. */
class Trip(outcome: DriveOutcome, before: Trip? = null) {
    private val runningMs: Long = outcome.runningMs + (before?.runningMs ?: 0L)

    val tallies: Map<String, Tally> = buildMap {
        before?.let { putAll(it.tallies) }
        for (t in outcome.tallies) if (t.rule.habit != null && t.chances > 0) put(t.rule.id, Tally(t.chances, t.found) + get(t.rule.id))
    }

    /** What the next trip is compared with; null when this one was too short to go by. */
    fun kept(): Map<String, Tally>? = tallies.takeIf { runningMs >= MIN_RUNNING_MS }
}
