package dev.cardiag.coach

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs

/**
 * What one lesson practice came to, kept to compare the next with. [values] and [chances] are keyed
 * by measure: the rule id for a count measure (its rate, found over chances), `"ruleId:evidence"`
 * for an evidence measure (its figure). [minutes], the engine-running time, is a stored field that
 * nothing reads yet.
 */
@Serializable
data class Practice(
    val lessonId: String,
    val endedAtWallMs: Long,
    val minutes: Int,
    val values: Map<String, Float>,
    val chances: Map<String, Int>,
)

/** A lesson's review of one drive: a row a measure, what changed since the last practice, and what to try next. */
@Serializable
data class LessonReview(
    val lessonId: String,
    val title: String,
    val description: String,
    val rows: List<Row>,
    val change: String,
    val next: String,
) {
    @Serializable
    data class Row(val label: String, val thisDrive: String, val lastTime: String)

    /** The engine-off line, e.g. "Lesson done: throttle control." */
    fun headline() = "Lesson done: ${title.lowercase()}."

    /** The review read aloud while parked, so it may use numbers. */
    fun spoken() = buildList {
        add("$title.")
        rows.filter { it.thisDrive != NONE }.forEach { add("${it.label}: ${it.thisDrive}${if (it.lastTime == NONE) "" else ", last time ${it.lastTime}"}.") }
        add(change)
        add("Next time, $next")
    }.joinToString(" ")
}

/**
 * Reviews a practice drive of [lesson] against [last], the previous practice of it. Returns the review
 * and the practice to keep, which is null when the drive was too short or gave too few chances to judge.
 */
fun review(
    lesson: Lesson,
    detectors: List<Detector>,
    runningMs: Long,
    description: String,
    last: Practice?,
    endedAtWallMs: Long,
): Pair<LessonReview, Practice?> = review(
    DriveOutcome(0L, runningMs, description, emptyList(), detectors.map { RuleTally(it.rule, it.chances, it.found, it.evidence.toMap()) }),
    lesson, last, endedAtWallMs,
)

/**
 * Reviews [outcome] as a practice of [lesson] against [last], the previous practice of it. Returns the review and the
 * practice to keep, which is null when the drive was too short or gave too few chances to judge.
 */
fun review(outcome: DriveOutcome, lesson: Lesson, last: Practice?, endedAtWallMs: Long): Pair<LessonReview, Practice?> {
    val runningMs = outcome.runningMs
    val now = lesson.measures.mapNotNull { m ->
        outcome.tallies.firstOrNull { it.rule.id == m.ruleId }?.let { Reading(m, it) }
    }
    val values = now.mapNotNull { r -> r.value?.let { r.key to it } }.toMap()
    val chances = now.associate { it.key to it.tally.chances }
    val rows = now.map { r ->
        LessonReview.Row(r.measure.label, r.show(values[r.key], chances.getValue(r.key)), last?.let { r.show(it.values[r.key], it.chances[r.key] ?: 0) } ?: NONE)
    }
    val next = now.filter { it.measure.evidence == null && it.tally.found > 0 }
        .maxByOrNull { it.value ?: 0f }?.measure?.next ?: lesson.nextWhenClean

    val enough = runningMs >= MIN_PRACTICE_MS && now.map { it.tally }.distinct().sumOf { it.chances } >= lesson.minChances
    val change = when {
        !enough -> "Too few chances to judge ${lesson.title.lowercase()} on this drive."
        last == null -> "Your first practice of this lesson; the next one is compared with it."
        else -> now.firstNotNullOfOrNull { r -> r.moved(last.values[r.key])?.let { if (it) r.measure.better else r.measure.worse } }
            ?: "About the same as last time."
    }
    val review = LessonReview(lesson.id, lesson.title, outcome.description, rows, change, next)
    return review to if (enough) Practice(lesson.id, endedAtWallMs, (runningMs / 60_000).toInt(), values, chances) else null
}

/** One measure and the tally of its rule. */
private class Reading(val measure: Measure, val tally: RuleTally) {
    val key = measure.evidence?.let { "${measure.ruleId}:$it" } ?: measure.ruleId

    /** The rate for a count measure, the figure for an evidence measure; null when there is none. */
    val value: Float? = when {
        measure.evidence != null -> tally.evidence[measure.evidence]
        tally.chances > 0 -> tally.found.toFloat() / tally.chances
        else -> null
    }

    fun show(v: Float?, chances: Int): String = when {
        v == null -> NONE
        measure.evidence != null -> "%,d %s".format(Locale.ENGLISH, round100(v), measure.unit)
        else -> "${Math.round(v * chances)} of $chances"
    }

    /** True when this drive is better than [before] by more than 20 %, false when worse, null when about the same or unknown. */
    fun moved(before: Float?): Boolean? {
        val now = value ?: return null
        before ?: return null
        val (a, b, min) = if (measure.evidence == null) Triple(now, before, RATE_STEP) else Triple(away(now), away(before), 0f)
        return if (abs(a - b) > min && abs(a - b) > SAME_SHARE * b) a < b else null
    }

    /** How far an rpm figure is from the rule's easy band; 0 inside it. */
    private fun away(rpm: Float): Float {
        val low = tally.rule.limits["easyLowRpm"] ?: error("rule ${measure.ruleId} has no easy band")
        val high = tally.rule.limits["easyHighRpm"] ?: error("rule ${measure.ruleId} has no easy band")
        return maxOf(0f, low - rpm, rpm - high)
    }
}

/** A row's figure when there is none. */
private const val NONE = "—"
private const val MIN_PRACTICE_MS = 3 * 60_000L
private const val SAME_SHARE = 0.2f
private const val RATE_STEP = 0.05f
