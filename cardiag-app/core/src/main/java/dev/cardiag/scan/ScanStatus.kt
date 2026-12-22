package dev.cardiag.scan

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/*
 * What a scan is, as types. In scan.json each is the text it always was ("running", "paused: moving", "failed: no
 * reply"); that text is written and read here alone. None of it is words for the screen: ScanText decides those.
 */

/** The engine during a scan: read from the car the app knows, or as the user said for another. */
@Serializable(with = EngineText::class)
enum class ScanEngine(internal val stored: String) {
    OFF("off"), RUNNING("running"),
}

internal object EngineText : StoredText<ScanEngine>("ScanEngine", { it.stored }, { s -> ScanEngine.entries.firstOrNull { it.stored == s } ?: ScanEngine.OFF })

/** Why a scan paused. */
enum class PauseWhy(internal val stored: String) {
    /** The user pressed Pause. */
    USER("paused"),
    /** It was being shared when Continue was pressed. */
    SHARING("sharing"),
    MOVING("moving"),
    SPEED_UNKNOWN("speed unknown"),
    SILENT("silent"),
    BOARD_FAULT("board fault"),
    /** The link dropped, in a scan made before the app could tell how (D54); also when no board could run it. */
    UNPLUGGED("unplugged"),
    STORAGE("storage"),
    BOARD_CANNOT_ASK("board cannot ask"),
    // D54: the four ways the link can drop that the phone tells apart, and the app letting the board go
    /** Android said the board was pulled out. */
    PULLED_OUT("link: unplugged"),
    READ_FAILED("link: read failed"),
    SEND_FAILED("link: send failed"),
    /** No reply to the phone's status checks for about 3 s. */
    NOT_ANSWERING("link: not answering"),
    LET_GO("link: let go"),
    /** Continue was pressed on another car: its VIN differs from the scan's (D54). */
    OTHER_CAR("other car"),
    /** Continue was pressed, and the car did not give its VIN to compare. */
    VIN_UNREAD("vin unread"),
    /** The long sweep needs the engine running (D54), and it stopped. */
    ENGINE_STOPPED("engine stopped"),
    /** The board did not take `O` for about 10 s: it has not heard the car steadily yet (firmware V1015). */
    BOARD_NOT_READY("board not ready"),
}

/** Where a scan stands. A paused scan's [Paused.why] is null when scan.json gives a reason this app does not know. */
@Serializable(with = StatusText::class)
sealed interface ScanStatus {
    data object Running : ScanStatus
    data class Paused(val why: PauseWhy?) : ScanStatus
    data object Done : ScanStatus

    /** Done or paused: nothing more is written to it until it is continued. */
    val settled: Boolean get() = this != Running
}

internal object StatusText : StoredText<ScanStatus>("ScanStatus", { s ->
    when (s) {
        ScanStatus.Running -> "running"
        ScanStatus.Done -> "done"
        is ScanStatus.Paused -> s.why?.let { "paused: ${it.stored}" } ?: "paused"
    }
}, { s ->
    when {
        s == "done" -> ScanStatus.Done
        s.startsWith("paused") -> ScanStatus.Paused(PauseWhy.entries.firstOrNull { it.stored == s.substringAfter(": ", "") })
        else -> ScanStatus.Running
    }
})

/** Why a first check failed. */
enum class CheckFail(internal val stored: String) { NO_REPLY("no reply"), BUS_DISTURBED("bus disturbed"), BOARD_FAULT("board fault") }

/**
 * The first check of a scan (design §2): [Passed], [Failed], or [NotNeeded] because an earlier scan of the car passed
 * it. A failure's [Failed.why] is null when scan.json gives a reason this app does not know.
 */
@Serializable(with = CheckText::class)
sealed interface FirstCheck {
    data object Passed : FirstCheck
    data object NotNeeded : FirstCheck
    data class Failed(val why: CheckFail?) : FirstCheck
}

internal object CheckText : StoredText<FirstCheck>("FirstCheck", { c ->
    when (c) {
        FirstCheck.Passed -> "passed"
        FirstCheck.NotNeeded -> "not needed"
        is FirstCheck.Failed -> c.why?.let { "failed: ${it.stored}" } ?: "failed"
    }
}, { s ->
    when (s) {
        "passed" -> FirstCheck.Passed
        "not needed" -> FirstCheck.NotNeeded
        else -> FirstCheck.Failed(CheckFail.entries.firstOrNull { it.stored == s.substringAfter(": ", "") })
    }
})

/** A type kept in scan.json as one string. */
internal abstract class StoredText<T : Any>(name: String, private val stored: (T) -> String, private val parse: (String) -> T) : KSerializer<T> {
    override val descriptor = PrimitiveSerialDescriptor("dev.cardiag.scan.$name", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(stored(value))
    override fun deserialize(decoder: Decoder): T = parse(decoder.decodeString())
}
