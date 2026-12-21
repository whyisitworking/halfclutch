package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerTest {
    private val book = RuleBook.load()
    private val habit = book.rules.single { it.id == "clutch-waiting" }
    private val after = book.rules.first { it.kind == Kind.AFTER }

    private fun speaker(level: Level) = Speaker(book.rules, { level })

    /** Cruising at 50 km/h, steady, nothing pressed. */
    private fun cruise(t: Long) = Moment(
        tMs = t, rpm = 2_000f, kmh = 50f, effort = 0.3f, pedal = 20f, coolant = 85f,
        clutch = false, brake = false, turning = false, jolt = 0f,
    )

    private fun stand(t: Long) = cruise(t).copy(kmh = 0f, rpm = 800f, pedal = 0f, effort = 0.1f)

    /** Feeds moments every 100 ms from [fromMs] to [toMs], and returns what was said, marking each as spoken. */
    private class Run(val s: Speaker) {
        val recent = Recent()
        val said = mutableListOf<Pair<Utterance, Long>>()
        fun play(fromMs: Long, toMs: Long, listening: Boolean = false, shape: (Long) -> Moment) {
            var t = fromMs
            while (t < toMs) {
                val m = shape(t)
                recent.add(m)
                s.next(m, recent, listening)?.let { s.spoken(it, t); said += it to t }
                t += 100
            }
        }
    }

    private fun run(level: Level) = Run(speaker(level))

    @Test fun silentNeverSpeaks() {
        val r = run(Level.SILENT)
        r.s.found(Finding(habit.id, 5_000))
        r.s.found(Finding(after.id, 5_000))
        r.play(0, 20_000, shape = ::cruise)
        r.play(20_000, 30_000, shape = ::stand)
        assertTrue(r.said.isEmpty())
    }

    @Test fun rareSaysOnceAndWaitsTenMinutes() {
        val r = run(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        assertEquals(Why.HABIT, r.said[0].first.why)
        assertEquals(habit.phrases.first(), r.said[0].first.text)
        // another rule, 5 minutes later: too soon
        val other = book.rules.first { it.kind == Kind.SPOKEN && it.id != habit.id }
        r.play(10_000, 300_000, shape = ::cruise)
        r.s.found(Finding(other.id, 300_000))
        r.play(300_000, 330_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        // after 10 minutes from the first: a fresh finding is said
        r.play(330_000, 610_000, shape = ::cruise)
        r.s.found(Finding(other.id, 610_000))
        r.play(610_000, 620_000, shape = ::cruise)
        assertEquals(2, r.said.size)
        // the same rule never again
        r.play(620_000, 1_300_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 1_300_000))
        r.play(1_300_000, 1_310_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }

    @Test fun rareIgnoresAfterRules() {
        val r = run(Level.RARE)
        r.s.found(Finding(after.id, 1_000))
        r.play(0, 10_000, shape = ::cruise)
        r.play(10_000, 20_000, shape = ::stand)
        assertTrue(r.said.isEmpty())
    }

    private fun speaksWith(shape: (Long) -> Moment, listening: Boolean = false): Boolean {
        val r = run(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 12_000, listening, shape)
        return r.said.isNotEmpty()
    }

    @Test fun notWhileBraking() = assertTrue(!speaksWith({ cruise(it).copy(brake = true) }))
    @Test fun notWhileTurning() = assertTrue(!speaksWith({ cruise(it).copy(turning = true) }))
    @Test fun speaksWhenTurningUnknown() = assertTrue(speaksWith({ cruise(it).copy(turning = null) }))
    @Test fun notWithClutchDown() = assertTrue(!speaksWith({ cruise(it).copy(clutch = true) }))
    @Test fun notAtHighEffort() = assertTrue(!speaksWith({ cruise(it).copy(effort = 0.7f) }))
    @Test fun notWhileListening() = assertTrue(!speaksWith(::cruise, listening = true))

    @Test fun notWhenSpeedOrPedalMoves() {
        assertTrue(!speaksWith({ cruise(it).copy(kmh = 50f + (it % 2_000) / 200f) }))
        assertTrue(!speaksWith({ cruise(it).copy(pedal = if (it % 2_000 < 1_000) 10f else 40f) }))
    }

    @Test fun dropsAfterThirtySeconds() {
        val r = run(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 40_000, listening = true, shape = ::cruise)
        r.play(40_000, 50_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }

    @Test fun oftenRepeatsAfterTwoMinutes() {
        val r = run(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.play(10_000, 100_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 100_000))
        r.play(100_000, 120_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        // the 100 s finding waits for two minutes after the first, and is said at 125 s
        r.play(120_000, 130_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 130_000))
        r.play(130_000, 140_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }

    @Test fun oftenSaysAfterRuleAtStandstill() {
        val r = run(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(after.id, 5_000))
        r.play(5_000, 20_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
        r.play(20_000, 24_000, shape = ::stand)
        assertEquals(1, r.said.size)
        assertEquals(Why.AFTER, r.said[0].first.why)
        // once per drive
        r.s.found(Finding(after.id, 30_000))
        r.play(24_000, 200_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun notAtAStandstillWhileBraking() {
        val r = run(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(after.id, 5_000))
        r.play(5_000, 30_000) { stand(it).copy(brake = true) }
        assertTrue(r.said.isEmpty())
        r.play(30_000, 31_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun praiseAfterThreeCleanChances() {
        val r = run(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.chance(habit.id, false)
        r.s.chance(habit.id, false)
        r.play(10_000, 100_000, shape = ::stand)
        assertEquals(1, r.said.size)
        r.s.chance(habit.id, false)
        r.play(100_000, 104_000, shape = ::stand)
        assertEquals(2, r.said.size)
        assertEquals(Why.PRAISE, r.said[1].first.why)
        assertEquals(habit.praise.first(), r.said[1].first.text)
        // once per drive
        repeat(3) { r.s.chance(habit.id, false) }
        r.play(104_000, 300_000, shape = ::stand)
        assertEquals(2, r.said.size)
    }

    @Test fun aHabitAgainRestartsTheCount() {
        val r = run(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        r.s.chance(habit.id, false)
        r.s.chance(habit.id, false)
        r.s.chance(habit.id, true)
        r.s.chance(habit.id, false)
        r.play(10_000, 100_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun sixtySecondsBetweenAny() {
        val r = run(Level.OFTEN)
        val other = book.rules.first { it.kind == Kind.SPOKEN && it.id != habit.id }
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 8_000, shape = ::cruise)
        r.s.found(Finding(other.id, 8_000))
        r.play(8_000, 30_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        // the second finding is dropped at 38 s, before 60 s from the first is over
        r.play(30_000, 80_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.found(Finding(other.id, 80_000))
        r.play(80_000, 90_000, shape = ::cruise)
        assertEquals(2, r.said.size)
        assertTrue(r.said[1].second - r.said[0].second >= 60_000)
    }

    @Test fun oneAtATimeUntilSpoken() {
        val s = speaker(Level.OFTEN)
        val recent = Recent()
        var first: Utterance? = null
        var second: Utterance? = null
        s.found(Finding(habit.id, 1_000))
        for (t in 0L until 8_000 step 100) {
            val m = cruise(t)
            recent.add(m)
            val u = s.next(m, recent, false)
            if (u != null) { if (first == null) first = u else second = u }
        }
        assertNotNull(first)
        assertNull(second)
    }

    @Test fun oneHabitAllDrive() {
        for ((level, most) in listOf(Level.RARE to 1, Level.OFTEN to 20)) {
            val r = run(level)
            var t = 0L
            while (t < 40 * 60_000L) {
                r.play(t, t + 90_000, shape = ::cruise)
                t += 90_000
                r.s.found(Finding(habit.id, t))
            }
            r.play(t, t + 10_000, shape = ::cruise)
            assertTrue("$level said ${r.said.size}", r.said.size in 1..most)
            assertEquals(r.said.size, r.s.said.size)
        }
    }

    @Test fun resetStartsANewDrive() {
        val r = run(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.reset()
        assertTrue(r.s.said.isEmpty())
        r.s.found(Finding(habit.id, 10_000))
        r.play(10_000, 15_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }
}
