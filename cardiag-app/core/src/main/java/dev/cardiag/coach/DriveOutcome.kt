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
    /** The tallies the next drive is compared with; null when this one was too short to go by. */
    fun kept(): Map<String, Tally>? =
        if (runningMs < MIN_RUNNING_MS) null else tallies.filter { it.rule.habit != null && it.chances > 0 }.associate { it.rule.id to Tally(it.chances, it.found) }

    companion object {
        /** From this drive's [detectors] and what was [said]; [kmh] is one road speed a second. Copies all it keeps. */
        fun of(detectors: List<Detector>, said: List<Pair<Utterance, Long>>, runningMs: Long, kmh: FloatArray, endedAtMs: Long) = DriveOutcome(
            endedAtMs, runningMs, describe(runningMs, kmh), said.toList(),
            detectors.map { RuleTally(it.rule, it.chances, it.found, it.evidence.toMap()) },
        )
    }
}
