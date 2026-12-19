package dev.cardiag.car

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How sure we are of what a value means. Only confirmed values may be shown as numbers. */
@Serializable
enum class Status { @SerialName("confirmed") CONFIRMED, @SerialName("likely") LIKELY, @SerialName("unknown") UNKNOWN }

@Serializable
data class Broadcast(val id: String, val start: Int, val length: Int, val littleEndian: Boolean, val scale: Float)

@Serializable
data class Signal(
    val key: String,
    val name: String,
    val unit: String,
    val area: String,
    val status: Status,
    val broadcast: Broadcast? = null,
    val note: String = "",
)

/** Everything specific to one car, read from a file. A second car is a second file. */
class CarProfile private constructor(private val file: ProfileFile) {
    @Serializable
    private data class Computer(val request: String, val reply: String)

    @Serializable
    private data class ProfileFile(
        val name: String,
        val fullName: String,
        val engineComputer: Computer,
        val ids: List<String>,
        val signals: List<Signal>,
    )

    val name: String get() = file.name
    val fullName: String get() = file.fullName

    /** Message types the car broadcasts, in the order the recorder page shows them. */
    val ids: List<Int> = file.ids.map { it.toInt(16) }
    val signals: List<Signal> get() = file.signals

    private val speed = file.signals.firstOrNull { it.key == "engine_speed" }?.broadcast
    private val speedId = speed?.id?.toInt(16) ?: -1
    val speedIsLikely = file.signals.firstOrNull { it.key == "engine_speed" }?.status != Status.CONFIRMED

    /** Engine speed in rpm if this message carries it, else null. */
    fun engineSpeed(id: Int, data: ByteArray, length: Int): Float? {
        if (id != speedId) return null
        val b = speed ?: return null
        if (length < b.start + b.length) return null
        var value = 0
        for (i in 0 until b.length) {
            val at = if (b.littleEndian) b.start + b.length - 1 - i else b.start + i
            value = (value shl 8) or (data[at].toInt() and 0xFF)
        }
        return value * b.scale
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun load(text: String) = CarProfile(json.decodeFromString<ProfileFile>(text))
    }
}
