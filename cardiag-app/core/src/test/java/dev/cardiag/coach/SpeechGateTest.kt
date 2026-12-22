package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What every way of speaking shares: muting, one phrase at a time, the road being quiet or at a standstill, and the tallies across a change of policy. */
class SpeechGateTest {
    private val book = RuleBook.load()
    private val habit = book.rules.single { it.id == "clutch-waiting" }
    private val after = book.rules.first { it.kind == Kind.AFTER }
    private val lessonIds = book.rules.filter { it.kind == Kind.SPOKEN }.take(2).map { it.id }
    private val mine = lessonIds[0]
    private val mine2 = lessonIds[1]

    private fun coach(level: Level) = SpeechRun(gate(CoachPolicy(book.rules, level)))

    private fun speaksWith(shape: (Long) -> Moment, listening: Boolean = false): Boolean {
        val r = coach(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 12_000, listening, shape)
        return r.said.isNotEmpty()
    }

    /** A policy is never asked to pick while the gate is muted, though time still passes for it. */
    @Test fun aPolicyNeverPicksWhileMuted() {
        var picks = 0
        var aged = 0
        val policy = object : SpeechPolicy {
            override fun found(f: Finding, gate: SpeechGate) = Unit
            override fun clean(ruleId: String, atMs: Long, marks: Marks, shows: Boolean, gate: SpeechGate) = Unit
            override fun age(nowMs: Long) { aged++ }
            override fun gapMs() = 0L
            override fun pick(m: Moment, recent: Recent, gate: SpeechGate): Utterance? { picks++; return null }
            override fun spoken(u: Utterance, atMs: Long) = Unit
        }
        val r = SpeechRun(gate(policy)).also { it.silent = true }
        r.play(0, 10_000, shape = ::cruise)
        assertEquals(0, picks)
        assertEquals(100, aged)
        r.silent = false
        r.play(10_000, 10_100, shape = ::cruise)
        assertEquals(1, picks)
    }

    @Test fun mutedNeverSpeaks() {
        val r = coach(Level.OFTEN).also { it.silent = true }
        r.s.found(Finding(habit.id, 5_000))
        r.s.found(Finding(after.id, 5_000))
        r.play(0, 20_000, shape = ::cruise)
        r.play(20_000, 30_000, shape = ::stand)
        assertTrue(r.said.isEmpty())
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

    /** A phrase waits while muted, and is dropped once 30 s old. */
    @Test fun dropsAfterThirtySeconds() {
        val r = coach(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 40_000, listening = true, shape = ::cruise)
        r.play(40_000, 50_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }

    @Test fun notAtAStandstillWhileBraking() {
        val r = coach(Level.OFTEN)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(after.id, 5_000))
        r.play(5_000, 30_000) { stand(it).copy(brake = true) }
        assertTrue(r.said.isEmpty())
        r.play(30_000, 31_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun oneAtATimeUntilSpoken() {
        val s = gate(CoachPolicy(book.rules, Level.OFTEN))
        val recent = Recent()
        var first: Utterance? = null
        var second: Utterance? = null
        s.found(Finding(habit.id, 1_000))
        for (t in 0L until 8_000 step 100) {
            val m = cruise(t)
            recent.add(m)
            val u = s.next(m, recent)
            if (u != null) { if (first == null) first = u else second = u }
        }
        assertNotNull(first)
        assertNull(second)
    }

    @Test fun beginStartsANewDrive() {
        val r = coach(Level.RARE)
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.begin(book.rules, CoachPolicy(book.rules, Level.RARE))
        assertTrue(r.s.said.isEmpty())
        r.s.found(Finding(habit.id, 10_000))
        r.play(10_000, 15_000, shape = ::cruise)
        assertEquals(2, r.said.size)
    }

    /** A finding not spoken now (a lesson about other rules) still breaks the run of clean chances for its praise. */
    @Test fun aFindingNotSpokenStillRestartsTheCount() {
        val coach = CoachPolicy(book.rules, Level.OFTEN)
        val r = SpeechRun(gate(coach))
        r.play(0, 5_000, shape = ::cruise)
        r.s.found(Finding(habit.id, 5_000))
        r.play(5_000, 10_000, shape = ::cruise)
        assertEquals(1, r.said.size)
        r.s.clean(habit.id)
        r.s.clean(habit.id)
        r.s.policy = LessonPolicy(book.rules, setOf("pedal-jab"))
        r.s.found(Finding(habit.id, 10_000))
        r.s.policy = coach
        r.s.clean(habit.id)
        r.play(10_000, 100_000, shape = ::stand)
        assertEquals(1, r.said.size)
    }

    @Test fun aMutedLessonSaysNothing() {
        val r = SpeechRun(gate(LessonPolicy(book.rules, setOf(mine)))).also { it.silent = true }
        r.s.found(Finding(mine, 1_000))
        r.s.clean(mine)
        r.play(0, 20_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }

    @Test fun leavingTheLessonDropsWhatItQueued() {
        val r = SpeechRun(gate(LessonPolicy(book.rules, lessonIds.toSet())))
        r.play(0, 5_000) { cruise(it).copy(brake = true) }
        r.s.found(Finding(mine, 5_000))
        r.s.clean(mine2)
        // the lesson is let go of mid-drive: the coach speaks on, in its own way
        r.s.policy = CoachPolicy(book.rules, Level.OFTEN)
        r.play(5_000, 30_000, shape = ::cruise)
        assertTrue(r.said.isEmpty())
    }
}
