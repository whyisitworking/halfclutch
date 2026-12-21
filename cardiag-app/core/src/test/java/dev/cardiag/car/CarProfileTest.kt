package dev.cardiag.car

import dev.cardiag.board.BoardListener
import dev.cardiag.board.Deaf
import dev.cardiag.board.SlcanParser
import dev.cardiag.board.readCanlog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CarProfileTest {
    private val verna = CarProfile.verna()

    @Test fun theVernaHasFourCylindersFiring1342() = assertEquals(listOf(1, 3, 4, 2), verna.firingOrder)

    /** The engine is drawn and moved from it, so a cylinder named twice or left out must not get that far. */
    @Test(expected = IllegalArgumentException::class) fun aFiringOrderMustNameEachCylinderOnce() {
        CarProfile.load(verna.text.replace("\"firingOrder\": [1, 3, 4, 2]", "\"firingOrder\": [1, 3, 3, 2]"))
    }

    private fun bytes(hex: String) = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    private fun speedsIn(capture: String): List<Float> {
        val speeds = mutableListOf<Float>()
        val parser = SlcanParser(object : BoardListener by Deaf {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                verna.engineSpeed!!.let { d -> if (d.id == id) d.read(data, length)?.let { speeds += it } }
            }
        })
        javaClass.getResourceAsStream(capture)!!.use { readCanlog(it) }.forEach { val b = (it.text + "\r").toByteArray(); parser.feed(b, b.size) }
        return speeds
    }

    @Test fun readsEngineSpeed() {
        val data = bytes("21 1B 5C 0C 1B 10 00 00")
        val speed = verna.engineSpeed!!
        assertEquals(0x316, speed.id)
        assertEquals(791f, speed.read(data, 8)!!, 0f)
        assertNull("too short", speed.read(data, 3))
    }

    @Test fun agreesWithTheCaptures() {
        val idling = speedsIn("/idling.log")
        assertTrue(idling.size > 250)
        assertTrue("${idling.min()}..${idling.max()}", idling.all { it in 789f..792.5f })
        assertTrue(speedsIn("/engine-off.log").let { it.size > 1_400 && it.all { v -> v == 0f } })
    }

    /** The user compared engine speed with the rev counter; nothing else has been checked yet. */
    @Test fun onlyEngineSpeedIsConfirmed() =
        assertEquals(listOf("engine_speed"), verna.signals.filter { it.status == Status.CONFIRMED }.map { it.key })

    private fun withBit(bit: Int, length: Int) = CarProfile.load(
        verna.text.replace("""
      "key": "pedal",""", """
      "key": "pedal_bit",
      "status": "likely",
      "broadcast": { "id": "329", "start": 3, "length": $length, "bit": $bit, "littleEndian": true, "scale": 1, "offset": 0 }
    },
    {
      "key": "pedal","""),
    )

    @Test fun readsABit() {
        val decoder = withBit(7, 1).decoder("pedal_bit")!!
        assertEquals(1f, decoder.read(bytes("00 00 00 80 00 00 00 00"), 8)!!, 0f)
        assertEquals(0f, decoder.read(bytes("FF FF FF 7F FF FF FF FF"), 8)!!, 0f)
    }

    @Test(expected = IllegalArgumentException::class) fun aBitNeedsLengthOne() {
        withBit(3, 2)
    }

    @Test(expected = IllegalArgumentException::class) fun aBitMustBeInsideTheByte() {
        withBit(8, 1)
    }

    @Test fun pedalBitsAreLikelyUntilTested() {
        assertTrue(verna.trusted("clutch_down"))
        assertTrue(verna.trusted("brake_on"))
        fun status(key: String) = verna.signals.single { it.key == key }.status
        assertEquals(Status.LIKELY, status("clutch_down"))
        assertEquals(Status.LIKELY, status("brake_on"))
        assertEquals(Status.CONFIRMED, status("engine_speed"))
        assertFalse(verna.trusted("no_such_signal"))
    }

    @Test fun readsThePedalSignals() {
        assertEquals(1f, verna.clutch!!.read(bytes("00 00 00 80 00 00 00 00"), 8)!!, 0f)
        assertEquals(1f, verna.brake!!.read(bytes("00 00 00 00 02 00 00 00"), 8)!!, 0f)
        assertEquals(0f, verna.brake!!.read(bytes("00 00 00 00 01 00 00 00"), 8)!!, 0f)
        assertEquals(50f, verna.pedal!!.read(bytes("00 00 00 00 00 00 80 00"), 8)!!, 1f)
    }

    @Test fun scalesAndOffsets() {
        fun value(key: String, hex: String) = verna.decoder(key)!!.read(bytes(hex), 8)!!
        assertEquals(44f, value("road_speed", "21 1B 5C 0C 1B 10 2C 00"), 0f)
        assertEquals(50f, value("engine_torque", "21 80 5C 0C 1B 10 2C 00"), .01f)
        assertEquals(90f, value("coolant", "40 B8 00 00 00 00 00 00"), .01f)
        assertEquals(14.6f, value("battery", "00 00 00 90 00 00 00 00"), .05f)
    }

    @Test fun seventeenTypesInTheApprovedOrder() = assertEquals(
        "0A0 0A1 18F 260 2A0 2C0 316 329 545 350 4F0 580 5E4 690 5A0 5A1 5A2",
        verna.ids.joinToString(" ") { "%03X".format(it) },
    )

    @Test fun nothingElseKnowsTheCar() {
        val code = listOf("core", "ui", "app").flatMap { File("../$it/src/main/java").walk() }.filter { it.extension == "kt" && it.name !in listOf("CarProfile.kt", "CardiagApp.kt") }
        val ids = verna.ids.map { "%03X".format(it) } + listOf("7E0", "7E8")
        val known = Regex("Verna|0x(${ids.joinToString("|")})\\b", RegexOption.IGNORE_CASE)
        val leaks = code.filter { known.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), leaks)
    }

    /** A scan asks the engine computer first; any other car's engine computer is found by asking every module. */
    @Test fun knowsWhereItsEngineComputerIsAsked() {
        assertEquals(0x7E0, verna.engineRequestId)
        assertNull(CarProfile.load(verna.text.replace("\"engineComputer\"", "\"somethingElse\"")).engineRequestId)
    }

    @Test fun carriesWhatTheScreenNeedsToKnow() {
        assertEquals(4_500f, verna.redLineRpm, 0f)
        assertEquals(0x316, verna.engineSpeed!!.id)
        assertEquals(0x329, verna.coolant!!.id)
    }
}
