package dev.cardiag.coach

import kotlinx.serialization.Serializable
import java.util.Locale

/**
 * What the coach says about one drive once it is over: its length, a plain description, and at most
 * two things that went well and two to improve. Kept until the next drive starts.
 */
@Serializable
data class CoachSummary(
    val endedAtMs: Long,
    val minutes: Int,
    val description: String,
    val well: List<Item>,
    val improve: List<Item>,
) {
    /** One rule's part in the summary. [saidAt] is the time it was said aloud, or "Not said aloud". */
    @Serializable
    data class Item(val ruleId: String, val title: String, val line: String, val reason: String? = null, val saidAt: String? = null)

    /** The engine-off line, e.g. "Drive done: two things went well, one to improve." */
    fun headline(): String {
        val parts = buildList {
            if (well.isNotEmpty()) add("${things(well.size)} went well")
            if (improve.isNotEmpty()) add(if (well.isEmpty()) "${things(improve.size)} to improve" else "${word(improve.size)} to improve")
        }
        return if (parts.isEmpty()) "Drive done: nothing to say this time." else "Drive done: ${parts.joinToString(", ")}."
    }

    private fun things(n: Int) = if (n == 1) "one thing" else "${word(n)} things"

    private fun word(n: Int) = NUMBER_WORDS.getOrElse(n) { n.toString() }
}

private val NUMBER_WORDS = listOf("no", "one", "two", "three", "four")

/**
 * Sums up a drive from its detectors and what was said ([said]: utterance and when, from the
 * [SpeechGate]). [kmh] is one road speed a second. [clock] turns a time into the phone's clock, e.g.
 * "14:32". Null for under three minutes of engine running.
 */
fun summarise(
    detectors: List<Detector>,
    said: List<Pair<Utterance, Long>>,
    runningMs: Long,
    kmh: FloatArray,
    endedAtMs: Long,
    clock: (Long) -> String,
): CoachSummary? = summarise(DriveOutcome.of(detectors, said, runningMs, kmh, endedAtMs), clock)

/**
 * The summary of a drive: its length, a plain description, and at most two things that went well and two to improve,
 * from the rules that are not lesson-only. [clock] turns a time into the phone's clock, e.g. "14:32". Null for under
 * three minutes of engine running.
 */
fun summarise(outcome: DriveOutcome, clock: (Long) -> String): CoachSummary? {
    if (outcome.runningMs < MIN_RUNNING_MS) return null
    val tallies = outcome.tallies.filterNot { it.lessonOnly }
    val well = buildList {
        for (d in tallies) if (d.chances >= d.rule.minChances && d.found == 0) add(CoachSummary.Item(d.rule.id, d.rule.wellTitle, fill(d.rule.well, d)))
        // a rule with upshift figures but too few clean chances may still show its easy upshifts
        addAll(tallies.filter { d -> none { it.ruleId == d.rule.id } }.mapNotNull(::easyUpshifts))
    }.take(2)

    val improve = tallies.filter { it.found > 0 }.sortedByDescending { it.found }.take(2).map { d ->
        val first = outcome.said.firstOrNull { (u, _) -> u.ruleId == d.rule.id && u.why != Why.PRAISE }
        CoachSummary.Item(d.rule.id, d.rule.title, fill(d.rule.improve, d), d.rule.reason, first?.let { clock(it.second) } ?: "Not said aloud")
    }

    return CoachSummary(outcome.endedAtMs, (outcome.runningMs / 60_000).toInt(), outcome.description, well, improve)
}

/** A drive in a few words, e.g. "14 minutes, town and open road". [kmh] is one road speed a second. */
internal fun describe(runningMs: Long, kmh: FloatArray) = "${runningMs / 60_000} minutes, ${traffic(kmh)}"

private fun fill(text: String, d: RuleTally) = text.replace("{n}", "%,d".format(Locale.ENGLISH, d.found)).replace("{chances}", "%,d".format(Locale.ENGLISH, d.chances))

/** Upshifts mostly in the easy band, with enough of them to say so. */
private fun easyUpshifts(d: RuleTally): CoachSummary.Item? {
    val upshifts = d.evidence["upshifts"] ?: return null
    val median = d.evidence["medianUpshiftRpm"] ?: return null
    val low = d.rule.limits["easyLowRpm"] ?: return null
    val high = d.rule.limits["easyHighRpm"] ?: return null
    if (upshifts < EASY_UPSHIFTS || median < low || median > high) return null
    val line = "Usual upshift near %,d rpm, in the easy %,d–%,d band".format(Locale.ENGLISH, round100(median), low.toInt(), high.toInt())
    return CoachSummary.Item(d.rule.id, "Easy upshifts", line)
}

internal fun round100(rpm: Float) = Math.round(rpm / 100f) * 100

/** From the median speed while moving. */
private fun traffic(kmh: FloatArray): String {
    val moving = kmh.filter { it >= STANDING_KMH }.sorted()
    val n = moving.size
    val median = when {
        n == 0 -> 0f
        n % 2 == 1 -> moving[n / 2]
        else -> (moving[n / 2 - 1] + moving[n / 2]) / 2
    }
    return when {
        median < SLOW_KMH -> "mostly slow traffic"
        median > OPEN_KMH -> "mostly open road"
        else -> "town and open road"
    }
}

private const val MIN_RUNNING_MS = 3 * 60_000L
private const val EASY_UPSHIFTS = 10
private const val SLOW_KMH = 25f
private const val OPEN_KMH = 60f
