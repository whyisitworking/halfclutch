package dev.cardiag.coach

import dev.cardiag.car.CarProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Profiles for tests that need a state the real file is not in yet. */
object TestProfiles {
    private val pedalKeys = setOf("clutch_down", "brake_on")

    /** The Verna with its clutch and brake bits marked confirmed, as they will be after the parked test. */
    fun confirmedPedals(): CarProfile {
        val root = Json.parseToJsonElement(CarProfile.verna().text).jsonObject
        var changed = 0
        val signals = root.getValue("signals").jsonArray.map { element ->
            val signal = element.jsonObject
            if (signal.getValue("key").jsonPrimitive.content in pedalKeys) {
                changed++
                JsonObject(signal + ("status" to JsonPrimitive("confirmed")))
            } else signal
        }
        check(changed == pedalKeys.size) { "expected both pedal signals in verna.json, found $changed" }
        return CarProfile.load(JsonObject(root + ("signals" to JsonArray(signals))).toString())
    }
}
