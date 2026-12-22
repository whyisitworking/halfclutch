package dev.cardiag.coach

import dev.cardiag.car.CarProfile
import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/**
 * Every line the coach says over the recorded drives, written out in docs/research/coach-lines-2026-12-22.md to be read
 * by a person. The drives are played in order as one driver's, so each is compared with the one before; the choice
 * between wordings is random in the car and fixed here. Run with CARDIAG_WRITE_LINES=1 to write the file again.
 */
class CoachLinesTest {
    @get:org.junit.Rule val folder = TemporaryFolder()
    private val profile = CarProfile.verna()
    private val book = RuleBook.load()
    private val doc = File("../../docs/research/coach-lines-2026-12-22.md")

    private class Line(val atMs: Long, val rule: Rule, val text: String, val praise: Boolean, val doing: String)
    private class Played(val id: String, val lines: List<Line>, val found: Map<String, Int>, val chances: Map<String, Int>)

    @Test fun lines() {
        val often = play(Level.OFTEN)
        val text = write(often, play(Level.RARE))
        if (System.getenv("CARDIAG_WRITE_LINES") == "1") doc.writeText(text)
        assertEquals("run with CARDIAG_WRITE_LINES=1", doc.readText(), text)
    }

    /** One coach over all the drives, an hour apart, as in an app that stays open. */
    private fun play(level: Level): List<Played> {
        var t = 0L
        var begun = 0L
        var phone = Motion()
        var recent = Recent()
        var lines = mutableListOf<Line>()
        val voice = object : CoachVoice {
            override fun say(text: String, done: (ok: Boolean) -> Unit) {
                val (rule, praise) = whose(text)
                lines += Line(t - begun, rule, text, praise, doing(recent, t))
                done(true)
            }
            override fun stop() = Unit
        }
        val coach = Coach(profile, book, LessonBook.load(), SummaryStore(folder.root.resolve("$level.json")), LessonStore(folder.root.resolve("lessons.json")),
            LastDriveStore(folder.root.resolve("$level-last.json")), voice, { t }, { "" }, { t }, Random(1))
        coach.settings(on = true, level = level)
        return SampleDrive.ids().map { id ->
            begun += 60 * 60_000L
            phone = Motion()
            recent = Recent()
            lines = mutableListOf()
            val watcher = moments(phone) { recent.add(it) }
            val both = CarFeed(profile, object : CarListener {
                override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) {
                    watcher.heard(tMs, known, moment)
                    coach.heard(tMs, known, moment)
                }
            }) { t }
            SampleDrive.play(id, both, { tm, ax, ay, az, gx, gy, gz ->
                phone.hear(begun + tm, ax, ay, az, gx, gy, gz)
                coach.motion(begun + tm, ax, ay, az, gx, gy, gz)
            }) { t = begun + it }
            // ending the drive leaves the detectors as they are, and the next one resets them
            val detectors = (Coach::class.java.getDeclaredField("detectors").apply { isAccessible = true }.get(coach) as List<*>).map { it as Detector }
            val played = Played(id, lines, detectors.associate { it.rule.id to it.found }, detectors.associate { it.rule.id to it.chances })
            repeat(12) { t += 250; coach.tick() }
            played
        }
    }

    /** The rule a phrase belongs to, and whether it is praise. */
    private fun whose(text: String): Pair<Rule, Boolean> {
        fun List<String>.has() = any { p -> Regex(p.split("{habit}").joinToString(".+") { Regex.escape(it) }).matches(text) }
        val rule = book.rules.single { it.phrases.has() || it.praise.has() }
        return rule to (rule.kind == Kind.PRAISE || rule.praise.has())
    }

    /** What the car is doing as a line is said, from the last few seconds. */
    private fun doing(recent: Recent, t: Long): String {
        val m = recent.at(t) ?: return "not known"
        val kmh = m.kmh ?: return "not known"
        if (kmh < STANDING_KMH) return "stopped for ${(t - (recent.standingSinceMs ?: t)) / 1_000} s"
        val change = kmh - (recent.at(t - 3_000)?.kmh ?: kmh)
        val how = when {
            change >= 2 -> "gently speeding up"
            change <= -2 -> "gently slowing"
            else -> "steady"
        }
        val foot = if ((m.pedal ?: 0f) <= 3f) "foot off the accelerator" else "light on the accelerator"
        return "$how at ${kmh.toInt()} km/h, $foot"
    }

    private fun time(ms: Long) = "%02d:%02d".format(ms / 60_000, ms / 1_000 % 60)

    private fun kind(l: Line) = if (l.praise) "praise" else if (l.rule.kind == Kind.REMINDER) "reminder" else "advice"

    private fun write(often: List<Played>, rare: List<Played>) = buildString {
        val all = often.flatMap { it.lines }
        appendLine("# What the coach says on the three recorded drives, 22 December 2026")
        appendLine()
        appendLine("Written by `CoachLinesTest` in `cardiag-app/core`, from the coach as it is in the app. To write it again after a change: `CARDIAG_WRITE_LINES=1 ./gradlew :core:test --tests '*CoachLinesTest'` in `cardiag-app/`. Do not edit it by hand.")
        appendLine()
        appendLine("The drives are played in order as one driver's, an hour apart, at the default pace (Often: a minute between lines). Times are from the start of the recording. Which wording of a point is used is chosen at random, so in the car the words differ but the points do not. The limits are first guesses.")
        for (d in often) {
            appendLine()
            appendLine("## Drive ${d.id}")
            appendLine()
            appendLine("${d.lines.size} lines, ${d.lines.count { it.praise }} of them praise.")
            appendLine()
            appendLine("| Time | Words | Kind | Point | The car then |")
            appendLine("|---|---|---|---|---|")
            for (l in d.lines) appendLine("| ${time(l.atMs)} | ${l.text} | ${kind(l)} | ${l.rule.name}${if (l.praise && l.rule.kind != Kind.PRAISE) ", mended" else ""} | ${l.doing} |")
        }
        appendLine()
        appendLine("## Before and after")
        appendLine()
        appendLine("Before is the coach up to commit 0bbeeee, from its golden files.")
        appendLine()
        appendLine("| Drive | Often before | Often now | of it praise | Rare before | Rare now |")
        appendLine("|---|---|---|---|---|---|")
        for ((i, d) in often.withIndex()) appendLine("| ${d.id} | ${OFTEN_BEFORE[i]} | ${d.lines.size} | ${d.lines.count { it.praise }} | ${RARE_BEFORE[i]} | ${rare[i].lines.size} |")
        appendLine("| Together | ${OFTEN_BEFORE.sum()} | ${all.size} | ${all.count { it.praise }} | ${RARE_BEFORE.sum()} | ${rare.sumOf { it.lines.size }} |")
        appendLine()
        appendLine("## Each point")
        appendLine()
        appendLine("Found and chances are over the three drives. A point can be found and not said: another was said less than a minute before, no quiet moment came while it was fresh, or a fault about the same thing took the praise back.")
        appendLine()
        appendLine("| Point | Kind | Found | Chances | Said before | Said now |")
        appendLine("|---|---|---|---|---|---|")
        val rules = book.active(profile)
        for (r in rules) {
            val said = all.filter { it.rule == r }
            val mended = said.count { it.praise && r.kind != Kind.PRAISE }
            appendLine("| ${r.name} | ${KINDS.getValue(r.kind)} | ${often.sumOf { it.found.getValue(r.id) }} | ${often.sumOf { it.chances.getValue(r.id) }} | ${if (r.id in LESSONS_BEFORE) "lessons only" else if (r.id in OLD) SAID_BEFORE[r.id] ?: 0 else "new"} | ${said.size}${if (mended > 0) " ($mended as praise for mending it)" else ""} |")
        }
    }

    private companion object {
        val OFTEN_BEFORE = listOf(7, 2, 4)
        val RARE_BEFORE = listOf(1, 0, 1)
        /** Points said before at Often, over the three drives. */
        val SAID_BEFORE = mapOf("riding-clutch" to 8, "accel-then-brake" to 2, "early-clutch" to 2, "rough-shift" to 1)
        val OLD = listOf("clutch-waiting", "riding-clutch", "slipping-clutch", "straining", "cold-revs", "early-clutch", "accel-then-brake", "hard-braking", "rough-shift", "long-idle")
        val LESSONS_BEFORE = listOf("sudden-lift", "slowing-on-power")
        val KINDS = mapOf(Kind.SPOKEN to "advice", Kind.AFTER to "advice, a little later", Kind.PRAISE to "praise", Kind.REMINDER to "reminder", Kind.REPORT to "report only")
    }
}
