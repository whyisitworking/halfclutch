package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The coach over the recorded drives at Often, with a voice that finishes at once. Whenever it speaks,
 * a second moment maker fed the same messages shows what the car was doing then.
 */
class CoachOnSamplesTest {
    @get:Rule val folder = TemporaryFolder()
    private val profile = CarProfile.verna()

    @Test fun samples() {
        for (id in SampleDrive.ids()) {
            var t = 0L
            val phone = Motion()
            var last: Moment? = null
            var runningMs = 0L
            val watcher = MomentMaker(profile, phone, { m ->
                last?.let { if ((m.rpm ?: 0f) >= RUNNING_RPM) runningMs += minOf(m.tMs - it.tMs, 1_000L) }
                last = m
            }, { t }).also { it.decoding = true }
            val said = mutableListOf<String>()
            val breaches = mutableListOf<String>()
            val voice = object : CoachVoice {
                override fun say(text: String, done: (ok: Boolean) -> Unit) {
                    val m = checkNotNull(last)
                    val moving = (m.kmh ?: 0f) >= STANDING_KMH
                    if (m.brake == true || (moving && m.clutch == true) || m.turning == true) {
                        breaches += "$id at ${m.tMs} ms: \"$text\" with $m"
                    }
                    said += text
                    done(true)
                }
                override fun stop() = Unit
            }
            val store = SummaryStore(folder.root.resolve("$id.json"))
            val coach = Coach(profile, RuleBook.load(), LessonBook.load(), store, LessonStore(folder.root.resolve("$id-lessons.json")), voice, { t }, { "" }, { t })
            coach.settings(on = true, level = Level.OFTEN)
            val both = object : BoardListener {
                override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                    watcher.onFrame(id, data, length, line, lineLength)
                    coach.onFrame(id, data, length, line, lineLength)
                }
                override fun onReply(text: String) = coach.onReply(text)
                override fun onRefused() = coach.onRefused()
                override fun onDamaged() = coach.onDamaged()
            }
            SampleDrive.play(id, both, { tm, ax, ay, az, gx, gy, gz ->
                phone.hear(tm, ax, ay, az, gx, gy, gz)
                coach.motion(tm, ax, ay, az, gx, gy, gz)
            }, ticking(coach) { t = it })
            silence(coach, t) { t = it }

            val summary = store.read()
            println("$id: ${runningMs / 60_000} min running, said ${said.size}: $said; ${summary?.headline()} ${summary?.description}")
            assertTrue(breaches.joinToString("\n"), breaches.isEmpty())
            assertFalse("$id: a number in $said", said.any { s -> s.any(Char::isDigit) })
            if (runningMs >= 3 * 60_000L) assertNotNull("$id: no summary", summary)
        }
    }

    /** Each lesson, chosen with the coach off and no voice, over the first recorded drive. */
    @Test fun lessonsOnTheFirstSample() {
        val id = SampleDrive.ids().first()
        for (lesson in LessonBook.load().lessons) {
            var t = 0L
            val name = "$id-${lesson.id}"
            val lessonStore = LessonStore(folder.root.resolve("$name-lessons.json"))
            val coach = Coach(profile, RuleBook.load(), LessonBook.load(), SummaryStore(folder.root.resolve("$name.json")),
                lessonStore, null, { t }, { "" }, { t })
            coach.lesson(lesson.id)
            SampleDrive.play(id, coach, coach::motion, ticking(coach) { t = it })
            silence(coach, t) { t = it }
            val r = checkNotNull(coach.state.value.review) { "$name: no review" }
            val counted = lessonStore.last(lesson.id) != null
            assertEquals("$name: counted", lesson.id != "warm-up", counted) // this drive started warm
            println("$name: counted $counted; ${r.description}; ${r.rows.joinToString { "${it.label}: ${it.thisDrive}" }}; ${r.change} Next time, ${r.next}")
        }
    }

    /** The car goes quiet: a few seconds of ticks with no message, as the cable is pulled. The drive ends on it. */
    private fun silence(coach: Coach, from: Long, at: (Long) -> Unit) {
        for (i in 1..12) { at(from + i * 250L); coach.tick() }
    }

    /** Moves the clock with [at], ticking [coach] every 250 ms as its owner does. */
    private fun ticking(coach: Coach, at: (Long) -> Unit): (Long) -> Unit {
        var tickAt = 0L
        return { t ->
            at(t)
            if (t - tickAt >= 250) { coach.tick(); tickAt = t }
        }
    }
}
