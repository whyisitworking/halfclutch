package dev.cardiag.car

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How sure we are of what a value means. Only confirmed values may be shown as numbers. */
@Serializable
enum class Status { @SerialName("confirmed") CONFIRMED, @SerialName("likely") LIKELY, @SerialName("unknown") UNKNOWN }

@Serializable
data class Broadcast(val id: String, val start: Int, val length: Int, val littleEndian: Boolean, val scale: Float, val offset: Float = 0f)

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

/** Reads one signal out of the message that carries it. */
class Decoder(val key: String, val likely: Boolean, private val from: Broadcast) {
    val id: Int = from.id.toInt(16)

    /** Null if the message is too short to hold it. */
    fun read(data: ByteArray, length: Int): Float? {
        if (length < from.start + from.length) return null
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
    @Serializable
    private data class Computer(val request: String, val reply: String)

    @Serializable
    private data class ProfileFile(
        val name: String,
        val title: String,
        val engineComputer: Computer,
        val ids: List<String>,
        val signals: List<Signal>,
    )

    val name: String get() = file.name
    /** Model, engine size and fuel, as the screen shows it. The app cannot read these from the car. */
    val title: String get() = file.title

    /** Message types the car broadcasts, in the order the recorder page shows them. */
    val ids: List<Int> = file.ids.map { it.toInt(16) }
    val signals: List<Signal> get() = file.signals

    /** Every signal that can be read by listening. */
    val decoders: List<Decoder> = file.signals.mapNotNull { s -> s.broadcast?.let { Decoder(s.key, s.status != Status.CONFIRMED, it) } }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun load(text: String) = CarProfile(json.decodeFromString<ProfileFile>(text), text)

        /** The user's car, the only one so far. */
        fun verna() = load(checkNotNull(CarProfile::class.java.getResource("/verna.json")).readText())
    }
}
