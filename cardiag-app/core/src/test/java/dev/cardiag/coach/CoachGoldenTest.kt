package dev.cardiag.coach

import dev.cardiag.car.CarProfile
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * What the coach made of the recorded drives, word for word, against what it made before M3 (kept in
 * src/test/resources/coach-golden/). Each drive is played at Rare and at Often with a voice that finishes at once,
 * and each lesson over the first drive with a voice and the coach off. A drive ends on silence, as in the car. The
 * summary's "said at" is the time itself.
 * Run with CARDIAG_WRITE_GOLDEN=1 to write the files again, only when a change of behaviour is meant.
 */
class CoachGoldenTest {
    @get:Rule val folder = TemporaryFolder()
    private val profile = CarProfile.verna()
    private val golden = File("src/test/resources/coach-golden")
    /** The coach picks one of a rule's phrases at random, so a phrase is written down as its rule, and whether it is praise. */
    private val whose = RuleBook.load().rules.flatMap { r -> r.phrases.map { it to r.id } + r.praise.map { it to "${r.id} praise" } }
        .also { pairs -> check(pairs.map { it.first }.toSet().size == pairs.size) { "a phrase belongs to two rules" } }.toMap()

    @Test fun plainDrives() = plainDrives(throughTheCar = false)
    @Test fun plainDrivesThroughTheCar() = plainDrives(throughTheCar = true)
    @Test fun lessonsOnTheFirstDrive() = lessons(throughTheCar = false)
    @Test fun lessonsOnTheFirstDriveThroughTheCar() = lessons(throughTheCar = true)

    /** [throughTheCar]: the coach hears a [CarState] fed every message, as the recorder's will; else it hears the messages. */
    private fun plainDrives(throughTheCar: Boolean) {
        for (id in SampleDrive.ids()) for (level in listOf(Level.RARE, Level.OFTEN)) {
            check("$id-${level.name.lowercase()}", id, throughTheCar) { it.settings(on = true, level = level) }
        }
    }

    private fun lessons(throughTheCar: Boolean) {
        val id = SampleDrive.ids().first()
        for (lesson in LessonBook.load().lessons) check("$id-${lesson.id}", id, throughTheCar) { it.lesson(lesson.id) }
    }

    /** Every rule's findings, chances and figures over each drive, with the pedal bits taken as confirmed. */
    @Test fun findings() {
        val book = RuleBook.load()
        for (id in SampleDrive.ids()) {
            val detectors = book.rules.map(::detectorFor)
            val recent = Recent()
            val motion = Motion()
            var t = 0L
            val maker = MomentMaker(TestProfiles.confirmedPedals(), motion, { m ->
                recent.add(m)
                for (d in detectors) d.step(m, recent)
            }, { t }).also { it.decoding = true }
            SampleDrive.play(id, maker, motion) { t = it }
            compare("$id-findings", detectors.joinToString("") { "${it.rule.id} ${it.found}/${it.chances} clean ${it.clean} ${it.evidence}\n" })
        }
    }

    private fun check(name: String, id: String, throughTheCar: Boolean, set: (Coach) -> Unit) = compare(name, run(name, id, throughTheCar, set))

    private fun compare(name: String, text: String) {
        val file = File(golden, "$name.txt")
        if (System.getenv("CARDIAG_WRITE_GOLDEN") == "1") {
            file.parentFile.mkdirs()
            file.writeText(text)
        }
        assertEquals(name, file.readText(), text)
    }

    private fun run(name: String, id: String, throughTheCar: Boolean, set: (Coach) -> Unit): String {
        var t = 0L
        val said = mutableListOf<String>()
        val voice = object : CoachVoice {
            override fun say(text: String, done: (ok: Boolean) -> Unit) { said += "$t ${whose.getValue(text)}"; done(true) }
            override fun stop() = Unit
        }
        val summaryFile = folder.root.resolve("$name.json")
        val lessonFile = folder.root.resolve("$name-lessons.json")
        val coach = Coach(profile, RuleBook.load(), LessonBook.load(), SummaryStore(summaryFile), LessonStore(lessonFile), voice, { t }, { "c$it" }, { 1_000_000 + t })
        set(coach)
        var tickAt = 0L
        SampleDrive.play(id, if (throughTheCar) CarFeed(profile, coach) { t } else coach, coach::motion) { at ->
            t = at
            if (t - tickAt >= 250) { coach.tick(); tickAt = t }
        }
        // the car goes quiet: the drive ends on silence
        repeat(12) { t += 250; coach.tick() }
        val s = coach.state.value
        return buildString {
            appendLine("driving ${s.driving} known ${s.known}")
            appendLine("said ${said.size}")
            said.forEach(::appendLine)
            appendLine("flags ${s.flags.joinToString { "${it.tMs} ${whose.getValue(it.label + ".")}" }}")
            appendLine("summary ${summaryFile.takeIf(File::exists)?.readText()}")
            appendLine("lessons ${lessonFile.takeIf(File::exists)?.readText()}")
        }
    }
}
