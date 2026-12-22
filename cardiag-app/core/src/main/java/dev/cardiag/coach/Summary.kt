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
 * The summary of a drive: its length, a plain description, and at most two things that went well and two to improve,
 * from the rules that are not lesson-only. "Went well" is habits that never showed, with one of its places for something
 * good when there is any; after a [lesson] the good only fills what the habits leave. Only a fault is to improve, and only
 * once it was found `minFound` times. [clock] turns a time into the phone's clock, e.g. "14:32". Null for under
 * three minutes of engine running.
 */
fun summarise(outcome: DriveOutcome, lesson: Boolean = false, clock: (Long) -> String): CoachSummary? {
    if (outcome.runningMs < MIN_RUNNING_MS) return null
    val tallies = outcome.tallies.filterNot { it.lessonOnly }
    fun well(d: RuleTally) = CoachSummary.Item(d.rule.id, d.rule.wellTitle, fill(d.rule.well, d))
    val told = tallies.filter { it.rule.well.isNotEmpty() }
    val habits = told.filter { it.rule.kind.fault && it.chances >= it.rule.minChances && it.found == 0 }
        // the rule for straining hears only hard work, not a change that lands too low
        .filter { it.rule.id != "straining" || (lowLandings(outcome.tallies) ?: 0f) <= LOW_LANDINGS }.map(::well)
    // a rule with upshift figures but too few clean chances may still show its easy upshifts, instead of its good changes
    val easy = tallies.filter { d -> habits.none { it.ruleId == d.rule.id } }.mapNotNull { easyUpshifts(it, outcome.tallies) }
    val good = easy + told.filter { it.rule.kind == Kind.PRAISE && it.found >= it.rule.minChances && mostly(it) && (easy.isEmpty() || it.rule.id != "good-change") }.map(::well)
    val first = if (good.isEmpty() || lesson) habits else habits.take(1)
    val well = (first + good + habits).distinctBy { it.title }.take(2)

    val improve = tallies.filter { it.rule.kind.fault && it.found >= it.rule.minFound }.sortedByDescending { it.found }.take(2).map { d ->
        val first = outcome.said.firstOrNull { (u, _) -> u.ruleId == d.rule.id && u.why != Why.PRAISE }
        CoachSummary.Item(d.rule.id, d.rule.title, fill(d.rule.improve, d), d.rule.reason, first?.let { clock(it.second) } ?: "Not said aloud")
    }

    return CoachSummary(outcome.endedAtMs, (outcome.runningMs / 60_000).toInt(), outcome.description, well, improve)
}

/** A drive in a few words, e.g. "14 minutes, town and open road". [kmh] is one road speed a second. */
internal fun describe(runningMs: Long, kmh: FloatArray) = "${runningMs / 60_000} minutes, ${traffic(kmh)}"

/** The share of upshifts that landed so low that the engine laboured, or null if none was seen to land. */
private fun lowLandings(all: List<RuleTally>): Float? {
    val landed = all.firstOrNull { it.rule.id == "good-change" }?.evidence ?: return null
    val landings = landed["landings"]?.takeIf { it > 0f } ?: return null
    return (landed["lowLandings"] ?: 0f) / landings
}

/** A line that says how many of how many is only good news when it is at least half of them. */
private fun mostly(d: RuleTally) = "{chances}" !in d.rule.well || d.found * 2 >= d.chances

private fun fill(text: String, d: RuleTally) = text.replace("{n}", "%,d".format(Locale.ENGLISH, d.found)).replace("{chances}", "%,d".format(Locale.ENGLISH, d.chances))
    .replace(ONE_OF_MANY) { it.value.replace("stretches", "stretch").removeSuffix("s") }

/** A lone 1, not the end of 21 or 1,001, with the plural the rules' texts have after a count. */
private val ONE_OF_MANY = Regex("""(?<![\d,])1 (times|(long )?stops|bends|rolls|pull-aways|pulls|steady stretches)\b""")

/**
 * Upshifts mostly begun in the easy band, with enough of them to say so, and hardly any that landed so low that the
 * engine laboured, as [GoodChange] saw among [all]. Landings not seen are no reason to praise.
 */
private fun easyUpshifts(d: RuleTally, all: List<RuleTally>): CoachSummary.Item? {
    val upshifts = d.evidence["upshifts"] ?: return null
    val median = d.evidence["medianUpshiftRpm"] ?: return null
    val low = d.rule.limits["easyLowRpm"] ?: return null
    val high = d.rule.limits["easyHighRpm"] ?: return null
    if (upshifts < EASY_UPSHIFTS || median < low || median > high) return null
    if (lowLandings(all).let { it == null || it > LOW_LANDINGS }) return null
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

internal const val MIN_RUNNING_MS = 3 * 60_000L
private const val EASY_UPSHIFTS = 10
private const val LOW_LANDINGS = 0.1f
private const val SLOW_KMH = 25f
private const val OPEN_KMH = 60f
