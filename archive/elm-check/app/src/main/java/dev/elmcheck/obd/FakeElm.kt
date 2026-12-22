package dev.elmcheck.obd

import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * In-app ELM327 + car simulator, so the checks can be tried without hardware.
 *
 * The simulated car is a made-up Hyundai-style diesel on 11-bit CAN with an engine ECU (7E0/7E8)
 * that answers KWP-style Mode 21 blocks, and a gearbox ECU (7E1/7E9). Values are invented.
 *
 * [Profile.GENUINE] behaves like a real ELM327. [Profile.BAD_CLONE] reproduces the clone faults
 * Car Scanner's developer lists: OK to any command, AT SH / AT CRA ignored, lost CAN frames, slow.
 * [Profile.SLOW_CLONE] behaves like the clone tried on the car on 2026-12-12 might: honest, but it
 * cuts long replies after five frames unless the ECU is asked to space its frames out.
 * [Profile.FIVE_FRAME_CLONE] is what that clone turned out to be: honest, but it never holds more
 * than five frames per request, whatever the settings. Raw frames (ATCAF0) get around it.
 */
class FakeElm(
    private val profile: Profile,
    seed: Long = 7,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) : ElmTransport {

    enum class Profile { GENUINE, BAD_CLONE, SLOW_CLONE, FIVE_FRAME_CLONE }

    private val rnd = Random(seed)
    private var echo = true
    private var headers = false
    private var spaces = true
    private var header = "7DF"
    private var receiveFilter: String? = null
    private var connected = false
    private val genuine get() = profile != Profile.BAD_CLONE
    private var fcData = "300000"
    private var fcUser = false

    /** SLOW_CLONE keeps only five frames of a reply unless the ECU is told to leave 10 ms or more between frames. */
    private val overruns get() = profile == Profile.FIVE_FRAME_CLONE ||
        (profile == Profile.SLOW_CLONE && !(fcUser && fcData.takeLast(2).toInt(16) >= 0x0A))

    private var caf = true
    private var cfc = true
    private var pending: List<List<Int>> = emptyList()
    private var pendingId = ""

    private val vin = "MALBM51RLHM000001" // fictional, Hyundai India-style prefix

    override suspend fun send(command: String, timeoutMs: Long): String {
        val c = command.uppercase().replace(" ", "")
        sleep(if (genuine) 25 else 110)
        val body = if (c.startsWith("AT")) at(c) else obd(c)
        return (if (echo) "$command\r" else "") + body + "\r\r"
    }

    override fun close() = Unit

    private fun at(c: String): String {
        val arg = c.drop(2)
        fun ok() = "OK"
        return when {
            arg == "Z" -> { echo = true; headers = false; spaces = true; header = "7DF"; receiveFilter = null; connected = false
                fcData = "300000"; fcUser = false; caf = true; cfc = true; pending = emptyList()
                "\r\rELM327 v" + if (profile == Profile.GENUINE) "1.5" else "2.1" }
            arg == "I" -> "ELM327 v" + if (profile == Profile.GENUINE) "1.5" else "2.1"
            arg == "@1" -> if (genuine) "OBDII to RS232 Interpreter" else "OK"
            arg == "RV" -> "12.6V"
            arg == "E0" -> { echo = false; ok() }
            arg == "E1" -> { echo = true; ok() }
            arg == "H0" -> { headers = false; ok() }
            arg == "H1" -> { headers = true; ok() }
            arg == "S0" -> { spaces = false; ok() }
            arg == "S1" -> { spaces = true; ok() }
            arg in setOf("L0", "L1", "AT0", "AT1", "AT2", "SP0", "SP6") -> ok()
            arg == "CAF0" || arg == "CAF1" -> { if (genuine) caf = arg == "CAF1"; ok() }
            arg == "CFC0" || arg == "CFC1" -> { if (genuine) cfc = arg == "CFC1"; ok() }
            arg == "FCSM0" -> { fcUser = false; ok() }
            arg == "FCSM1" -> { fcUser = true; ok() }
            arg.startsWith("FCSD") && arg.length == 10 -> { fcData = arg.drop(4); ok() }
            arg == "DPN" -> if (connected) "A6" else "A0"
            arg == "AR" -> { receiveFilter = null; ok() }
            arg.startsWith("SH") && arg.length == 5 -> { if (genuine) header = arg.drop(2); ok() }
            arg.startsWith("CRA") && arg.length == 6 -> { if (genuine) receiveFilter = arg.drop(3); ok() }
            arg.startsWith("FCSH") || arg.startsWith("FCSD") -> ok()
            else -> if (genuine) "?" else "OK"
        }
    }

    /** Automatic formatting off: [c] is one raw 8-byte frame, and replies are printed one frame per line. */
    private fun rawObd(c: String): String {
        val b = c.chunked(2).map { it.toIntOrNull(16) ?: return "?" }
        if (b.size != 8) return "?"
        fun print(frames: List<List<Int>>) = (if (overruns) frames.take(5) else frames)
            .joinToString("\r") { pendingId + (if (spaces) " " else "") + hex(it) }
        if (b[0] == 0x30) {
            if (pending.isEmpty()) return "NO DATA"
            val n = if (b[1] == 0) pending.size else b[1]
            val out = pending.take(n)
            pending = pending.drop(n)
            return print(out)
        }
        pending = emptyList()
        if (b[0] !in 1..7 || header !in setOf("7E0", "7E1")) return "NO DATA"
        val payload = answer(header, c.substring(2, 2 + 2 * b[0])) ?: return "NO DATA"
        pendingId = replyId(header)
        if (receiveFilter != null && pendingId != receiveFilter) return "NO DATA"
        val frames = split(payload)
        val block = if (!cfc) 0 else if (fcUser) fcData.substring(2, 4).toInt(16) else 0
        val now = if (!cfc) 1 else if (block == 0) frames.size else 1 + block
        pending = frames.drop(now)
        return print(frames.take(now))
    }

    private fun obd(c: String): String {
        if (!caf) return rawObd(c)
        val search = if (!connected) { connected = true; "SEARCHING...\r" } else ""
        if (!genuine && c == "010C" && rnd.nextInt(100) < 4) return search + "NO DATA"

        val targets = when (if (genuine) header else "7DF") {
            "7DF" -> listOf("7E0", "7E1")
            "7E0", "7E1" -> listOf(header)
            else -> emptyList()
        }
        val replies = targets.mapNotNull { ecu -> answer(ecu, c)?.let { replyId(ecu) to it } }
            .filter { (id, _) -> receiveFilter == null || id == receiveFilter }
        if (replies.isEmpty()) return search + "NO DATA"
        return search + replies.joinToString("\r") { (id, payload) -> format(id, payload) }
    }

    private fun replyId(ecu: String) = when (ecu) { "7E0" -> "7E8"; else -> "7E9" }

    private fun answer(ecu: String, c: String): List<Int>? {
        if (ecu == "7E1") return if (c == "0100") listOf(0x41, 0x00, 0x80, 0x00, 0x00, 0x00) else null
        val ascii = vin.map { it.code }
        return when (c) {
            "0100" -> listOf(0x41, 0x00, 0xBE, 0x3E, 0xB8, 0x11)
            "010C" -> (800 + rnd.nextInt(60)).let { rpm -> (rpm * 4).let { listOf(0x41, 0x0C, it shr 8, it and 0xFF) } }
            "0902" -> listOf(0x49, 0x02, 0x01) + ascii
            "2101" -> listOf(0x61, 0x01) + List(40) { (it * 37 + 11) and 0xFF }
            "2102" -> listOf(0x61, 0x02) + List(22) { (it * 13 + 5) and 0xFF }
            "2103", "2104", "2105" -> listOf(0x7F, 0x21, 0x12)
            "1A90" -> listOf(0x5A, 0x90) + ascii
            else -> if (c.startsWith("22")) listOf(0x7F, 0x22, 0x11) else null
        }
    }

    private fun hex(bytes: List<Int>) = bytes.joinToString(if (spaces) " " else "") { "%02X".format(it) }

    /** Formats one ECU reply the way an ELM327 prints it, splitting into ISO-TP frames. */
    private fun split(payload: List<Int>): List<List<Int>> {
        val frames = mutableListOf<List<Int>>()
        if (payload.size <= 7) {
            frames += (listOf(payload.size) + payload).padEnd()
        } else {
            frames += listOf(0x10 or (payload.size shr 8), payload.size and 0xFF) + payload.take(6)
            var seq = 1
            payload.drop(6).chunked(7).forEach { chunk ->
                frames += (listOf(0x20 or (seq and 0x0F)) + chunk).padEnd()
                seq++
            }
        }
        return frames
    }

    private fun format(id: String, payload: List<Int>): String {
        val frames = split(payload)
        val kept = if (!genuine && frames.size > 1) {
            listOf(frames[0]) + frames.drop(1).filter { rnd.nextInt(100) >= 25 }
        } else if (overruns) frames.take(5) else frames

        if (headers) return kept.joinToString("\r") { id + (if (spaces) " " else "") + hex(it) }
        // Headers off: single frame shows data only; multi-frame uses the numbered format.
        if (frames.size == 1) return hex(payload)
        return "%03X\r".format(payload.size) + kept.mapIndexed { i, f ->
            "${(i and 0x0F).toString(16).uppercase()}: " + hex(if (i == 0) f.drop(2) else f.drop(1))
        }.joinToString("\r")
    }

    private fun List<Int>.padEnd() = this + List(8 - size) { 0xAA }
}
