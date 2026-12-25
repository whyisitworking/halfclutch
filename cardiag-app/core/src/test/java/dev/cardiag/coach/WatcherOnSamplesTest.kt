package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.live.CarState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app's coach says on the sample drives what the experiment that taught it says (poc/coach/live.py, which writes
 * coach-says.txt with the trees): the same moments, judged the same, and the same words at the same time.
 */
class WatcherOnSamplesTest {
    private val trees = Trees.load()
    private var now = 0L

    @Test fun `says what it was taught`() {
        val expected = LinkedHashMap<String, MutableList<String>>()
        javaClass.getResource("/coach-says.txt")!!.readText().trim().lines().forEach { if (it.startsWith("drive ")) expected[it.drop(6)] = ArrayList() else expected.values.last() += it }
        assertEquals(SampleDrive.ids().toSet(), expected.keys)
        for ((id, lines) in expected) {
            val moments = ArrayList<List<String>>()
            val said = ArrayList<String>()
            val watcher = Watcher(trees, speaks = { now > 15_150 }, judged = { t, k, p -> moments += listOf("$t ${k.name.lowercase()}", "${p[0]}", "${p[1]}") }) {
                said += "s ${it.tMs} ${it.momentMs} ${it.reason.name.lowercase()} ${it.text}"
            }
            play(id, watcher)
            // the app begins once it knows the car, a second or two into the drive
            fun late(tMs: String) = tMs.toLong() > 15_000
            val wanted = lines.filter { it.startsWith("m ") }.map { it.split(" ") }.filter { late(it[1]) }.map { listOf("${it[1]} ${it[2]}", it[3], it[4]) }
            val seen = moments.filter { late(it[0].substringBefore(" ")) }.sortedWith(compareBy({ it[0].substringBefore(" ").toLong() }, { it[0] }))
            assertEquals(id, wanted.map { it[0] }.joinToString("\n"), seen.map { it[0] }.joinToString("\n"))
            for ((w, s) in wanted.zip(seen)) for (i in 1..2) assertEquals("$id ${w[0]}", w[i].toDouble(), s[i].toDouble(), .002)
            assertEquals(id, lines.filter { it.startsWith("s ") && late(it.split(" ")[1]) }.joinToString("\n"), said.filter { late(it.split(" ")[1]) }.joinToString("\n"))
            assertTrue(said.size > 5)
        }
    }

    private fun play(id: String, watcher: Watcher) {
        val car = CarState(CarProfile.verna())
        now = 0
        val messages = object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                val m = car.heard(id, data, length, now)
                watcher.heard(now, car.known, m)
            }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }
        SampleDrive.play(id, messages, watcher::motion) { now = it }
    }
}
