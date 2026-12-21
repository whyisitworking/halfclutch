package dev.cardiag.car

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How sure we are of what a value means. It travels with every shared drive. */
@Serializable
internal enum class Status { @SerialName("confirmed") CONFIRMED, @SerialName("likely") LIKELY, @SerialName("unknown") UNKNOWN }

@Serializable
internal data class Broadcast(
    val id: String,
    val start: Int,
    val length: Int,
    val littleEndian: Boolean,
    val scale: Float,
    val offset: Float = 0f,
    /** Set to read one bit (0 is the lowest) of the byte at [start]; the value is then 0 or 1. */
    val bit: Int? = null,
) {
    init {
        if (bit != null) require(length == 1 && bit in 0..7) { "a bit signal is one byte long and names a bit from 0 to 7: $this" }
    }
}

@Serializable
internal data class Signal(val key: String, val status: Status, val broadcast: Broadcast? = null)

/** Reads one signal out of the message that carries it. */
class Decoder internal constructor(private val from: Broadcast) {
    val id: Int = from.id.toInt(16)

    /** Null if the message is too short to hold it. */
    fun read(data: ByteArray, length: Int): Float? {
        if (length < from.start + from.length) return null
        if (from.bit != null) return if ((data[from.start].toInt() shr from.bit) and 1 == 1) 1f else 0f
        var value = 0
        for (i in 0 until from.length) {
            val at = if (from.littleEndian) from.start + from.length - 1 - i else from.start + i
            value = (value shl 8) or (data[at].toInt() and 0xFF)
        }
        return value * from.scale + from.offset
    }
}

/** Everything specific to one car, read from a file. A second car is a second file. */
class CarProfile private constructor(
    private val file: ProfileFile,
    /** The profile as written, to send along with a drive: it says what the bytes mean, and how sure that is. */
    val text: String,
) {
    /** The ids the engine computer is asked on and answers from, as hex. */
    @Serializable
    private data class EngineComputer(val request: String, val reply: String? = null)

    @Serializable
    private data class ProfileFile(
        val firingOrder: List<Int>,
        val redLineRpm: Float,
        val coldBelowCelsius: Float,
        val warmFromCelsius: Float,
        val ids: List<String>,
        val signals: List<Signal>,
        val engineComputer: EngineComputer? = null,
    )

    init {
        require(file.firingOrder.sorted() == (1..file.firingOrder.size).toList()) { "the firing order must name each cylinder once: ${file.firingOrder}" }
    }

    /** The cylinders, numbered from 1, in the order they fire. Their number is its size. */
    val firingOrder: List<Int> get() = file.firingOrder

    /** Where the red zone of the rev counter starts. */
    val redLineRpm: Float get() = file.redLineRpm
    val coldBelowCelsius: Float get() = file.coldBelowCelsius
    val warmFromCelsius: Float get() = file.warmFromCelsius

    /** The id the engine computer is asked on; null when the profile does not say. */
    val engineRequestId: Int? = file.engineComputer?.request?.toInt(16)

    /** Message types the car broadcasts; [CarCheck] knows the car by them. */
    val ids: List<Int> = file.ids.map { it.toInt(16) }
    internal val signals: List<Signal> get() = file.signals

    /** rpm */
    val engineSpeed = decoder("engine_speed")

    /** km/h */
    val roadSpeed = decoder("road_speed")

    /** Percent. Means nothing while the engine stands still. */
    val torque = decoder("engine_torque")

    /** °C */
    val coolant = decoder("coolant")

    /** Percent. */
    val pedal = decoder("pedal")

    /** 1 when the clutch pedal is down. */
    val clutch = decoder("clutch_down")

    /** 1 when the brake pedal is on. */
    val brake = decoder("brake_on")

    /** True when the user has checked the signal against the car. */
    fun confirmed(key: String) = signals.firstOrNull { it.key == key }?.status == Status.CONFIRMED

    /** True when the signal is confirmed or likely. A guess that is only unknown is not trusted. */
    fun trusted(key: String) = signals.firstOrNull { it.key == key }?.status.let { it == Status.CONFIRMED || it == Status.LIKELY }

    internal fun decoder(key: String): Decoder? = signals.firstOrNull { it.key == key }?.broadcast?.let { Decoder(it) }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        internal fun load(text: String) = CarProfile(json.decodeFromString<ProfileFile>(text), text)

        /** The user's car, the only one so far. */
        fun verna() = load(checkNotNull(CarProfile::class.java.getResource("/verna.json")).readText())
    }
}
