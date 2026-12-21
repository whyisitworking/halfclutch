package dev.cardiag.coach

import org.junit.Assert.assertTrue
import org.junit.Test

/** The ten detectors over the recorded drives, with the pedal bits taken as confirmed. Prints found/chances. */
class DetectorsOnSamplesTest {
    private val book = RuleBook.load()
    private val profile = TestProfiles.confirmedPedals()

    private fun run(id: String): List<Detector> {
        val detectors = book.rules.map(::detectorFor)
        val recent = Recent()
        val motion = Motion()
        var t = 0L
        val maker = MomentMaker(profile, motion, { m ->
            recent.add(m)
            for (d in detectors) d.step(m, recent)
        }, { t }).also { it.decoding = true }
        SampleDrive.play(id, maker, motion) { t = it }
        return detectors
    }

    @Test fun samples() {
        val drives = SampleDrive.ids()
        val results = drives.associateWith(::run)
        println("found/chances" + drives.joinToString("") { " | $it" })
        for ((i, rule) in book.rules.withIndex()) {
            println(rule.id + drives.joinToString("") { " | " + results.getValue(it)[i].let { d -> "${d.found}/${d.chances}" } })
        }
        val rough = drives.map { results.getValue(it)[book.rules.indexOfFirst { r -> r.id == "rough-shift" }].evidence }
        println("rough-shift evidence: $rough")

        fun of(ruleId: String) = drives.map { results.getValue(it).single { d -> d.rule.id == ruleId } }
        for (id in listOf("pedal-jab", "sudden-lift", "slowing-on-power", "cold-effort")) {
            val d = of(id)
            println("$id found ${d.sumOf { it.found }} of ${d.sumOf { it.chances }} chances")
            for (x in d) assertTrue("$id found ${x.found} of ${x.chances}", x.found * 2 <= x.chances)
        }
        for (d in of("straining")) assertTrue("straining found ${d.found}", d.found <= 3)
        assertTrue(of("accel-then-brake").sumOf { it.chances } >= 10)
        // a chance is a stop with the engine running for holdS; these drives have four
        assertTrue(of("clutch-waiting").sumOf { it.chances } >= 4)
    }
}
