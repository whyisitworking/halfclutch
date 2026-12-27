package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.live.CarState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app's coach finds on the sample drives what the experiment that taught it finds (poc/coach/live.py, which writes
 * coach-says.txt with the trees), and judges it the same. The words are the app's own (D76).
 */
class WatcherOnSamplesTest {
    private val trees = Trees.load()
    private var now = 0L

    @Test fun `finds and judges as it was taught`() {
        val expected = LinkedHashMap<String, MutableList<String>>()
        javaClass.getResource("/coach-says.txt")!!.readText().trim().lines().forEach { if (it.startsWith("drive ")) expected[it.drop(6)] = ArrayList() else expected.values.last() += it }
        assertEquals(SampleDrive.ids().toSet(), expected.keys)
        for ((id, lines) in expected) {
            val moments = ArrayList<List<String>>()
            val said = ArrayList<Remark>()
            val dots = sortedMapOf<Long, Dot>()
            val watcher = Watcher(trees, judged = { t, k, p -> moments += listOf("$t ${k.name.lowercase()}", "${p[0]}", "${p[1]}") }, mark = { dots[it.tMs] = it }) { said.add(it) }
            play(id, watcher)
            // the app begins once it knows the car, a second or two into the drive
            fun late(tMs: String) = tMs.toLong() > 15_000
            val wanted = lines.filter { it.startsWith("m ") }.map { it.split(" ") }.filter { late(it[1]) }.map { listOf("${it[1]} ${it[2]}", it[3], it[4]) }
            val seen = moments.filter { late(it[0].substringBefore(" ")) }.sortedWith(compareBy({ it[0].substringBefore(" ").toLong() }, { it[0] }))
            assertEquals(id, wanted.map { it[0] }.joinToString("\n"), seen.map { it[0] }.joinToString("\n"))
            for ((w, s) in wanted.zip(seen)) for (i in 1..2) assertEquals("$id ${w[0]}", w[i].toDouble(), s[i].toDouble(), .002)
            assertTrue(said.size > 5)
            for ((a, b) in said.zipWithNext()) assertTrue("$id: never one over the other: $a $b", b.tMs >= a.tMs + a.saysMs)
            // a mistake spoken of is never on a dot that says otherwise, and praise never on a red one
            for (r in said.filter { !it.reason.aside }) {
                // its own dot, or that of what it was part of
                val dot = dots[r.momentMs] ?: dots.headMap(r.momentMs).run { getValue(lastKey()) }
                assertTrue("$id: $r on $dot", r.momentMs - dot.tMs <= 4_500)
                assertEquals("$id: $r on $dot", !r.good && r.reason.mistake, dot.verdict == Verdict.BAD)
            }
            for (r in said.filter { it.again && !it.fixed }) assertTrue("$r came before", said.any { it.reason == r.reason && it.tMs < r.tMs })
            for (r in said.filter { it.fixed }) assertTrue("$r was a mistake before", said.last { it.reason == r.reason && it.tMs < r.tMs }.let { !it.fixed && !it.good })
        }
    }

    /** What is praised must have been so, by the car's own numbers and not by what the [Watcher] made of them. */
    @Test fun `a mistake is put right only if it was`() {
        var checked = 0
        for (id in SampleDrive.ids()) {
            val d = Ticks { }
            val said = ArrayList<Remark>()
            val watcher = Watcher(trees) { said.add(it) }
            play(id, watcher, d)
            fun row(tMs: Long) = ((tMs - d.startMs) / Ticks.TICK_MS).toInt()
            for ((n, r) in said.withIndex()) if (r.fixed) {
                val t = row(r.momentMs); val j = row(r.tMs)
                val mistake = said.take(n).last { it.reason == r.reason }
                assertTrue("$id: $r is no news", r.tMs - mistake.tMs < 610_000)
                val brake = (t..j).takeWhile { d.brake[it] }
                when (r.reason) {
                    Reason.BEND -> assertTrue("$id: turned while braking: $r", brake.none { d.turn[it] > 2.5 })
                    Reason.PULLBRAKE -> assertTrue("$id: braked for ${brake.size} rows: $r", brake.size <= 16)
                    Reason.STRUGGLE -> assertTrue("$id: the revs did not build: $r", d.rpm[j] - d.rpm[t] >= 150 || (t..j).all { d.rpm[it] >= 1250 })
                    Reason.EARLY -> {
                        fun gear(r: Remark) = Regex("[1-4](st|nd|rd|th)").find(r.why)!!.value
                        assertEquals("$id: another gear", gear(mistake), gear(r))
                    }
                    else -> Unit
                }
                checked++
            }
            // "third again" only after third
            for ((n, r) in said.withIndex()) Regex("^(\\w+) (again at this speed|came too early again)").find(r.why)?.let { m ->
                assertTrue("$id: $r", said.take(n).last { it.reason == r.reason && !it.fixed }.why.contains(m.groupValues[1]))
            }
        }
        assertTrue("$checked", checked > 5)
    }

    /** What it tells beforehand is so at that very time, by the car's own numbers, and is not said over and over (D77). */
    @Test fun `it asks for a gear only when the revs do`() {
        val cues = ArrayList<Remark>()
        for (id in SampleDrive.ids()) {
            val d = Ticks { }
            val said = ArrayList<Remark>()
            play(id, Watcher(trees) { said.add(it) }, d)
            for (r in said.filter { it.reason.cue }) {
                val j = ((r.tMs - d.startMs) / Ticks.TICK_MS).toInt()
                val g = d.gear(j - 4, j + 1)
                assertFalse("$id: $r", d.clutch[j] || d.brake[j])
                if (r.reason == Reason.LOWER) assertTrue("$id: $r in $g at ${d.rpm[j]}", g >= 3 && d.rpm[j] < 1_060)
                // the next gear would still turn fast enough not to be called too early
                else assertTrue("$id: $r in $g at ${d.rpm[j]}", Ticks.perKmh(g + 1)!! * d.speed[j] > if (g == 1) 1_150 else 1_290)
                val to = Regex("[1-5]").find(r.act)!!.value.toInt()
                if (r.reason == Reason.HIGHER) { assertEquals("$id: $r", g + 1, to); assertTrue("$id: the foot is coming off: $r", (0..6).all { d.pedal[j - it] in 15.0..60.0 }) }
                // and the gear it names is not itself too high
                else assertTrue("$id: $r", to < g && (to == 2 || Ticks.perKmh(to)!! * d.speed[j] >= 1_300))
            }
            for (k in listOf(Reason.LOWER, Reason.HIGHER)) for ((a, b) in said.filter { it.reason == k }.zipWithNext()) assertTrue("$id: $a $b", b.tMs - a.tMs > 10_000)
            for ((n, r) in said.withIndex()) if (r.why.startsWith("Still in")) assertTrue("$id: $r", said.take(n).last { it.reason.asks == Reason.LOWER && !it.fixed }.let { r.tMs - it.tMs in 10_000..40_000 && (it.reason == Reason.EARLY || it.act == r.act) })
            // nobody is blamed for doing as told, nor before there was time to, nor praised for not doing it
            for ((n, r) in said.withIndex()) for (cue in said.take(n).filter { it.reason.cue }) {
                val after = r.tMs - cue.tMs
                if (cue.reason == Reason.HIGHER && after < 5_000) assertFalse("$id: $cue $r", r.reason == Reason.EARLY && !r.fixed || r.reason == Reason.UPBRAKE)
                if (cue.reason == Reason.LOWER && r.reason == Reason.GEAR && !r.fixed) assertTrue("$id: $cue $r", after > 3_000 && r.momentMs > cue.tMs)
                val j = ((r.tMs - d.startMs) / Ticks.TICK_MS).toInt()
                if (cue.reason == Reason.LOWER && r.reason in setOf(Reason.STEADY, Reason.SQUEEZE, Reason.ROLL)) assertTrue("$id: $cue $r", after > 8_000 || d.gear(j - 8, j + 1) < 3)
            }
            // the same thing asked for again so soon is one with the first time (D79)
            for ((k, rs) in said.filter { !it.good && it.reason != Reason.HARDSTOP }.groupBy { it.reason.asks }) for ((a, b) in rs.zipWithNext()) assertTrue("$id: $k, twice: $a $b", b.tMs - a.tMs > 10_000 || (d.gears(a.tMs - 2_500, b.tMs).size > 1))
            for (r in said.filter { it.reason == Reason.WAIT && !it.fixed }) assertTrue("$id: already moving off: $r", d.pedal[((r.tMs - d.startMs) / Ticks.TICK_MS).toInt()] < 4)
            for (r in said.filter { it.reason == Reason.PULLBRAKE && !it.fixed }) assertTrue("$id: just praised: $r", said.none { it.reason == Reason.ROLL && r.tMs - it.tMs in 0..10_000 })
            for (r in said) {
                val j = ((r.tMs - d.startMs) / Ticks.TICK_MS).toInt()
                if (r.reason == Reason.STEADY) assertTrue("$id: $r", kotlin.math.abs(d.accel[j]) < .3)
                if (r.reason == Reason.ROLL) assertTrue("$id: $r", (j - 28..j).none { d.brake[it] || d.clutch[it] || d.pedal[it] >= 4 })
            }
            // told or not, one press is one mistake
            val offered = ArrayList<Remark>()
            play(id, Watcher(trees) { offered.add(it); it.again })
            for (k in Reason.entries.filter { it.mistake }) for ((a, b) in offered.filter { it.reason == k && !it.fixed }.zipWithNext()) assertTrue("$id: one press, twice: $a $b", b.tMs - a.tMs > 5_000)
            for (k in Reason.entries.filter { it.mistake }) for ((a, b) in said.filter { it.reason == k && !it.fixed }.zipWithNext()) assertTrue("$id: at once again: $a $b", b.tMs - a.tMs > 5_000)
            for (r in said.filter { it.reason == Reason.GEAR && !it.fixed }) assertTrue("$id: it picked up speed: $r", d.rpm[((r.tMs - d.startMs) / Ticks.TICK_MS).toInt()] < 1_200)
            cues += said.filter { it.reason.cue }
        }
        assertEquals("both kinds", setOf(Reason.LOWER, Reason.HIGHER), cues.map { it.reason }.toSet())
    }

    /** A small correction is of something neither good nor bad, and is so by the car's own numbers (D79). */
    @Test fun `the small corrections are true`() {
        val seen = HashSet<Reason>()
        for (id in SampleDrive.ids()) {
            val d = Ticks { }
            val said = ArrayList<Remark>()
            val dots = sortedMapOf<Long, Dot>()
            play(id, Watcher(trees, mark = { dots[it.tMs] = it }) { r ->
                if (r.reason.hint) assertFalse("$id: it was good: $r", dots[r.momentMs]?.verdict in setOf(Verdict.GOOD, Verdict.BEST))
                said.add(r)
            }, d)
            for (r in said.filter { it.reason.hint }) {
                seen += r.reason
                val t = ((r.momentMs - d.startMs) / Ticks.TICK_MS).toInt()
                val j = ((r.tMs - d.startMs) / Ticks.TICK_MS).toInt()
                val dot = dots[r.momentMs] ?: dots.headMap(r.momentMs).run { getValue(lastKey()) }
                assertTrue("$id: it was a mistake: $r", dot.verdict != Verdict.BAD)
                assertTrue("$id: while braking: $r", !d.brake[j] || d.speed[j] < 2)
                when (r.reason) {
                    Reason.NEUTRAL -> assertTrue("$id: $r", d.clutch[j] && d.speed[j] < 1)
                    Reason.SOFTBRAKE -> assertTrue("$id: $r", (t..j).minOf { d.accel[it] } in -3.5..-2.0)
                    Reason.SLOWPEDAL -> assertTrue("$id: $r", (t - 3..j - 5).any { d.pedal[it + 5] - d.pedal[it] > 22 })
                    Reason.LITTLEREVS -> assertTrue("$id: the revs did not dip: $r", (t - 8..t + 7).minOf { d.rpm[it] } < 700)
                    Reason.MOREREVS -> assertTrue("$id: $r", (t - 10..t).none { d.brake[it] } && d.rpm[t - 1] < d.rpm[t + 10])
                    Reason.LETDROP -> assertTrue("$id: $r", d.rpm[t - 1] > d.rpm[t + 10])
                    Reason.QUICKER -> assertTrue("$id: $r", d.rpm[t - 1] < d.rpm[t + 10])
                    else -> error("$r is no small correction")
                }
            }
            // never while it polishes
            assertFalse("$id", said.any { it.reason.aside && it.again })
        }
        assertTrue("$seen", seen.containsAll(listOf(Reason.SOFTBRAKE, Reason.SLOWPEDAL, Reason.NEUTRAL)))
    }

    /** A small correction never costs a mistake its words (D79). */
    @Test fun `no mistake is lost to a small correction`() {
        for (id in SampleDrive.ids()) {
            fun mistakes(speaks: (Reason) -> Boolean) = ArrayList<Remark>().also { all -> play(id, Watcher(trees, speaks) { all.add(it) }) }.filter { it.reason.mistake && !it.fixed }.map { it.momentMs to it.reason }
            val lost = mistakes { !it.hint } - mistakes { true }.toSet()
            assertEquals("$id", emptyList<Any>(), lost)
            fun all(speaks: (Reason) -> Boolean, polish: Boolean) = ArrayList<Remark>().also { all -> play(id, Watcher(trees, speaks) { r -> (!polish || r.again).also { if (it) all.add(r) } }) }
            for (polish in listOf(false, true)) assertEquals("$id: put right", emptyList<Any>(), all({ !it.hint }, polish).filter { it.fixed }.map { it.momentMs } - all({ true }, polish).filter { it.fixed }.map { it.momentMs }.toSet())
            // nor to praise of what led to it
            assertEquals("$id: praised", emptyList<Any>(), mistakes { it != Reason.ROLL }.filter { it.second == Reason.PULLBRAKE } - mistakes { true }.toSet())
        }
    }

    /** What was done is judged the same whatever the coach may say of it, and when (D76). */
    @Test fun `the dots are the same in every mode`() {
        for (id in SampleDrive.ids()) {
            fun dots(speaks: (Reason) -> Boolean, say: (Remark) -> Boolean) = sortedMapOf<Long, Dot>().also { all -> play(id, Watcher(trees, speaks, mark = { all[it.tMs] = it }, say = say)) }
            val feedback = dots({ true }) { true }
            assertEquals("$id: polishing", feedback, dots({ true }) { it.again })
            assertEquals("$id: passive", feedback, dots({ true }) { false })
            assertEquals("$id: muted", feedback, dots({ false }) { true })
            assertEquals("$id: saying why", feedback, sortedMapOf<Long, Dot>().also { all -> play(id, Watcher(trees, mark = { all[it.tMs] = it }, explains = { true }) { true }) })
        }
    }

    private fun Ticks.gears(from: Long, to: Long): Set<Int> = (((from - startMs) / Ticks.TICK_MS).toInt().coerceAtLeast(4)..((to - startMs) / Ticks.TICK_MS).toInt()).map { gear(it - 4, it + 1) }.filter { it > 0 }.toSet()

    /** "Well lifted", and then "you braked too late", cannot both be so. */
    @Test fun `a green lift is not followed by a red brake`() {
        for (id in SampleDrive.ids()) {
            val dots = sortedMapOf<Long, Dot>()
            val kinds = HashMap<Long, Happening>()
            val said = ArrayList<Remark>()
            play(id, Watcher(trees, judged = { t, k, _ -> kinds.putIfAbsent(t, k) }, mark = { dots[it.tMs] = it }) { said.add(it) })
            for (b in said.filter { it.reason == Reason.PULLBRAKE && !it.fixed })
                assertTrue("$id: $b", dots.subMap(b.momentMs - 6_000, b.momentMs).values.none { it.verdict > Verdict.FINE && kinds[it.tMs] == Happening.LIFT })
        }
    }

    /** Why a mistake matters is told once on each drive, with the first of its kind; it costs next to nothing else, and nothing is said over it (D80). */
    @Test fun `why it matters is told the first time`() {
        var missed = 0
        for (id in SampleDrive.ids()) {
            val short = ArrayList<Remark>().also { all -> play(id, Watcher(trees) { all.add(it) }) }
            val said = ArrayList<Remark>().also { all -> play(id, Watcher(trees, explains = { true }) { all.add(it) }) }
            val told = HashSet<Reason>()
            for (r in said) {
                val because = r.reason.because
                if (because == null || r.fixed) continue
                assertEquals("$id ${r.tMs} ${r.text}", told.add(r.reason), r.text.endsWith(because))
            }
            assertTrue("$id: nothing explained", told.isNotEmpty())
            for ((a, b) in said.zipWithNext()) assertTrue("$id: ${b.text} over ${a.text}", b.tMs >= a.tMs + a.saysMs)
            val mistakes = { all: List<Remark> -> all.count { it.reason.mistake && !it.fixed } }
            missed += mistakes(short) - mistakes(said)
            fun rested(all: List<Remark>) = all.filter { it.reason == Reason.WAIT && it.fixed }.map { it.momentMs }
            assertEquals("$id: no word for doing as told", emptyList<Long>(), rested(short) - rested(said).toSet())
            // the same drive read again: every comment is still there, and the first with time for it says why
            val again = short.explained()
            assertEquals(id, short.filter { !it.reason.aside }.map { it.tMs }, again.filter { !it.reason.aside }.map { it.tMs })
            for ((a, b) in again.zipWithNext()) assertTrue("$id: ${b.text} over ${a.text}", b.tMs >= a.tMs + a.saysMs)
            for ((reason, all) in again.groupBy { it.reason }) assertTrue("$id $reason", all.count { it.text.endsWith(reason.because ?: "none") } <= 1)
        }
        assertTrue("$missed mistakes of 27 not told", missed <= 1)
    }

    /** A mistake or a small correction has a reason, and nothing else does; "Neutral, if you're waiting." is no correction of anything yet. */
    @Test fun `every mistake has its why`() {
        for (r in Reason.entries) assertEquals(r.name, r.mistake || r.hint && r != Reason.NEUTRAL, r.because != null)
    }

    /** A press of the accelerator is part of the change it comes with, not another thing done. */
    @Test fun `one thing done has one dot`() {
        for (id in SampleDrive.ids()) {
            val dots = sortedMapOf<Long, Dot>()
            play(id, Watcher(trees, mark = { dots[it.tMs] = it }) { true })
            val close = dots.keys.zipWithNext().filter { (a, b) -> b - a <= 200 }
            assertTrue("$id: $close", close.size <= dots.size / 50)
        }
    }

    private fun play(id: String, watcher: Watcher, rows: Ticks? = null) {
        val car = CarState(CarProfile.verna())
        now = 0
        val messages = object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                val m = car.heard(id, data, length, now)
                watcher.heard(now, car.known, m)
                if (m != null) rows?.heard(m)
            }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }
        SampleDrive.play(id, messages, { t, a, b, c, d, e, f -> watcher.motion(t, a, b, c, d, e, f); rows?.motion(t, a, b, c, d, e, f) }) { now = it }
    }
}
