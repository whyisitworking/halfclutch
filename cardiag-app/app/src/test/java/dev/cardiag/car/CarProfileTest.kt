package dev.cardiag.car

import dev.cardiag.board.BoardListener
import dev.cardiag.board.Deaf
import dev.cardiag.board.SlcanParser
import dev.cardiag.board.readCanlog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CarProfileTest {
    private val verna = CarProfile.load(File("src/main/assets/verna.json").readText())

    private fun bytes(hex: String) = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    private fun speedsIn(capture: String): List<Float> {
        val speeds = mutableListOf<Float>()
        val parser = SlcanParser(object : BoardListener by Deaf {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                verna.engineSpeed(id, data, length)?.let { speeds += it }
            }
        })
        javaClass.getResourceAsStream(capture)!!.use { readCanlog(it) }.forEach { val b = (it.text + "\r").toByteArray(); parser.feed(b, b.size) }
        return speeds
    }

    @Test fun readsEngineSpeed() {
        val data = bytes("21 1B 5C 0C 1B 10 00 00")
        assertEquals(791f, verna.engineSpeed(0x316, data, 8)!!, 0f)
        assertNull(verna.engineSpeed(0x2C0, data, 8))
        assertNull("too short", verna.engineSpeed(0x316, data, 3))
    }

    @Test fun agreesWithTheCaptures() {
        val idling = speedsIn("/idling.log")
        assertTrue(idling.size > 250)
        assertTrue("${idling.min()}..${idling.max()}", idling.all { it in 789f..792.5f })
        assertTrue(speedsIn("/engine-off.log").let { it.size > 1_400 && it.all { v -> v == 0f } })
    }

    @Test fun engineSpeedIsOnlyLikely() = assertEquals(Status.LIKELY, verna.signals.single { it.key == "engine_speed" }.status)

    @Test fun seventeenTypesInTheApprovedOrder() = assertEquals(
        "0A0 0A1 18F 260 2A0 2C0 316 329 545 350 4F0 580 5E4 690 5A0 5A1 5A2",
        verna.ids.joinToString(" ") { "%03X".format(it) },
    )

    @Test fun nothingElseKnowsTheCar() {
        val code = File("src/main/java").walk().filter { it.extension == "kt" && it.name != "CarProfile.kt" }
        val leaks = code.filter { f -> f.readText().let { "Verna" in it || Regex("0x(316|7E0|7E8)").containsMatchIn(it) } }.map { it.name }.toList()
        assertEquals(emptyList<String>(), leaks)
    }
}
