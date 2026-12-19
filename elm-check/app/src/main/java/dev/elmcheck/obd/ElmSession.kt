package dev.elmcheck.obd

data class LogEntry(val atMs: Long, val command: String, val reply: String, val tookMs: Long)

enum class ReplyKind { DATA, NO_DATA, ERROR, TIMEOUT }

data class ObdReply(
    val request: String,
    val kind: ReplyKind,
    val lines: List<String>,
    val parsed: ParsedReply,
    val errorText: String? = null,
    val tookMs: Long,
) {
    val messages get() = parsed.messages
    val problems get() = parsed.problems
}

/**
 * Read-only safety: the app may only send OBD/diagnostic *read* services.
 * 01 live data, 02 freeze frame, 03 stored codes, 07 pending codes, 09 vehicle info,
 * 1A KWP read ECU identification, 21 KWP read data by local id, 22 UDS read data by id.
 * Anything that clears codes, opens sessions, unlocks security, writes or runs routines is refused.
 */
object ReadOnlyGuard {
    val allowedServices = setOf(0x01, 0x02, 0x03, 0x07, 0x09, 0x1A, 0x21, 0x22)

    fun check(request: String) {
        val hex = request.replace(" ", "")
        require(hex.length >= 2 && hex.length % 2 == 0 && hex.all { it.isDigit() || it.uppercaseChar() in 'A'..'F' }) {
            "Not a hex request: $request"
        }
        val service = hex.substring(0, 2).toInt(16)
        require(service in allowedServices) { "Refusing non-read service 0x%02X".format(service) }
    }

    /**
     * A raw 8-byte CAN frame, sent with the adapter's automatic formatting off. Only two kinds pass:
     * a single-frame request for an allowed read service, zero-padded, and an ISO-TP flow-control
     * "continue" frame (30, block size, separation time up to 127 ms, zero-padded). Flow control
     * carries no diagnostic service; it only lets the ECU carry on with a reply it has started.
     */
    fun checkRawFrame(frame: String) {
        val hex = frame.replace(" ", "")
        require(hex.length == 16 && hex.all { it.isDigit() || it.uppercaseChar() in 'A'..'F' }) {
            "A raw frame must be exactly 8 hex bytes: $frame"
        }
        val b = hex.chunked(2).map { it.toInt(16) }
        when (b[0]) {
            in 0x01..0x07 -> {
                require(b[1] in allowedServices) { "Refusing non-read service 0x%02X".format(b[1]) }
                require(b.drop(1 + b[0]).all { it == 0 }) { "Raw request must be zero-padded: $frame" }
            }
            0x30 -> require(b[2] <= 0x7F && b.drop(3).all { it == 0 }) { "Refusing unusual flow-control frame: $frame" }
            else -> throw IllegalArgumentException("Refusing raw frame type 0x%02X".format(b[0]))
        }
    }
}

class ElmSession(
    private val transport: ElmTransport,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val start = now()
    val log = mutableListOf<LogEntry>()
    var bus: Bus = Bus.UNKNOWN

    private val errorWords = listOf(
        "?", "CAN ERROR", "BUS ERROR", "BUS BUSY", "BUFFER FULL", "DATA ERROR", "<DATA ERROR",
        "<RX ERROR", "FB ERROR", "STOPPED", "UNABLE TO CONNECT", "ACT ALERT", "LV RESET", "ERR",
    )

    private suspend fun exchange(command: String, timeoutMs: Long): Pair<String?, Long> {
        val t0 = now()
        val raw = try {
            transport.send(command, timeoutMs)
        } catch (e: ElmTimeoutException) {
            log += LogEntry(t0 - start, command, "[TIMEOUT] " + e.partial.trim(), now() - t0)
            return null to (now() - t0)
        }
        val took = now() - t0
        log += LogEntry(t0 - start, command, raw.trim(), took)
        return raw to took
    }

    /** Cleaned reply lines: no echo, prompt, "SEARCHING...", or blank lines. */
    fun cleanLines(raw: String, command: String): List<String> {
        val squashed = command.replace(" ", "").uppercase()
        return raw.split('\r', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { it.replace(" ", "").uppercase() == squashed }
            .filterNot { it.uppercase().startsWith("SEARCHING") || it.uppercase().startsWith("BUS INIT") }
    }

    /** AT command; returns the cleaned reply joined with '|' or "TIMEOUT". */
    suspend fun at(command: String, timeoutMs: Long = 2000): String {
        val (raw, _) = exchange(command, timeoutMs)
        raw ?: return "TIMEOUT"
        return cleanLines(raw, command).joinToString("|")
    }

    suspend fun request(hex: String, timeoutMs: Long = 3000): ObdReply {
        ReadOnlyGuard.check(hex)
        return send(hex, timeoutMs)
    }

    /** Sends one raw CAN frame; only meaningful after ATCAF0. See [ReadOnlyGuard.checkRawFrame]. */
    suspend fun rawFrame(hex: String, timeoutMs: Long = 3000): ObdReply {
        ReadOnlyGuard.checkRawFrame(hex)
        return send(hex, timeoutMs)
    }

    private suspend fun send(hex: String, timeoutMs: Long): ObdReply {
        val (raw, took) = exchange(hex, timeoutMs)
        val empty = ParsedReply(emptyList(), emptyList(), false, 0)
        raw ?: return ObdReply(hex, ReplyKind.TIMEOUT, emptyList(), empty, "no reply", took)
        val lines = cleanLines(raw, hex)
        val upper = lines.map { it.uppercase() }
        if (upper.any { it.contains("NO DATA") }) return ObdReply(hex, ReplyKind.NO_DATA, lines, empty, null, took)
        val err = upper.firstOrNull { line -> errorWords.any { line == it || line.startsWith(it) } }
        if (err != null || lines.isEmpty()) {
            return ObdReply(hex, ReplyKind.ERROR, lines, empty, err ?: "empty reply", took)
        }
        return ObdReply(hex, ReplyKind.DATA, lines, ResponseParser.parse(lines, bus), null, took)
    }

    fun transcript(): String = log.joinToString("\n") {
        "%7d ms  %-14s (%4d ms)  %s".format(it.atMs, it.command, it.tookMs, it.reply.replace("\r", " | ").replace("\n", " | "))
    }

    fun close() = transport.close()
}
