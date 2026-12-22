package dev.elmcheck.obd

/** One complete diagnostic message from one ECU, after ISO-TP reassembly. */
data class EcuMessage(val ecu: String, val data: List<Int>) {
    val hex: String get() = data.joinToString(" ") { "%02X".format(it) }
}

data class ParsedReply(
    val messages: List<EcuMessage>,
    /** Reassembly faults: lost/duplicated/short frames, garbage lines. Any entry means the adapter mangled the reply. */
    val problems: List<String>,
    /** True if the lines carried no CAN/K-line header although headers were switched on. */
    val headersMissing: Boolean,
    /** Number of raw frames (lines) the reply was made of. */
    val frameCount: Int,
)

enum class Bus { CAN_11, CAN_29, KLINE, UNKNOWN }

/**
 * Turns the text lines an ELM327 prints into ECU messages and checks ISO-TP framing.
 *
 * Expected input is with headers ON (ATH1) and spaces ON (ATS1), e.g. for a VIN:
 *   7E8 10 14 49 02 01 31 44 34      first frame, 0x014 = 20 bytes total
 *   7E8 21 47 50 30 30 52 35 35      consecutive frame #1
 *   7E8 22 42 31 32 33 34 35 36      consecutive frame #2
 * Adapters that ignore ATH1 print the numbered headers-off format instead; that is parsed too.
 */
object ResponseParser {

    private val numberedLine = Regex("^([0-9A-F]):\\s*(.*)$")

    private val packedCan11 = Regex("[0-9A-Fa-f]{3}([0-9A-Fa-f]{2}){1,8}")
    private val lengthLine = Regex("^[0-9A-F]{3}$")

    fun parse(lines: List<String>, bus: Bus): ParsedReply {
        val clean = lines.map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return ParsedReply(emptyList(), emptyList(), false, 0)

        if (clean.any { numberedLine.matches(it) } || (clean.size > 1 && lengthLine.matches(clean[0]))) {
            return parseNumbered(clean)
        }

        val problems = mutableListOf<String>()
        val frames = mutableListOf<Pair<String, List<Int>>>()
        var headersMissing = false

        for (raw in clean) {
            // With spaces off (ATS0) an 11-bit CAN line is the 3-digit id run together with the data bytes.
            val line = if (bus == Bus.CAN_11 && packedCan11.matches(raw)) {
                raw.take(3) + " " + raw.drop(3).chunked(2).joinToString(" ")
            } else raw
            val tokens = line.split(Regex("\\s+"))
            val header: String
            val bytes: List<Int>?
            when {
                bus == Bus.CAN_11 || (bus == Bus.UNKNOWN && tokens[0].length == 3) -> {
                    if (tokens[0].length != 3 || tokens[0].toIntOrNull(16) == null) {
                        headersMissing = true
                        header = "???"
                        bytes = toBytes(tokens)
                    } else {
                        header = tokens[0]
                        bytes = toBytes(tokens.drop(1))
                    }
                }
                bus == Bus.CAN_29 -> {
                    if (tokens.size < 5) { headersMissing = true; header = "???"; bytes = toBytes(tokens) } else {
                        header = tokens.take(4).joinToString("")
                        bytes = toBytes(tokens.drop(4))
                    }
                }
                bus == Bus.KLINE -> {
                    // 3 header bytes (priority, target, source), data, 1 checksum byte.
                    val all = toBytes(tokens)
                    if (all == null || all.size < 5) { header = "???"; bytes = all; headersMissing = true } else {
                        header = "%02X".format(all[2])
                        bytes = all.subList(3, all.size - 1)
                    }
                    if (bytes != null) frames += header to bytes else problems += "Unreadable line: \"$line\""
                    continue
                }
                else -> { header = "???"; bytes = toBytes(tokens); headersMissing = true }
            }
            if (bytes == null) problems += "Unreadable line: \"$line\"" else frames += header to bytes
        }

        if (bus == Bus.KLINE) {
            return ParsedReply(frames.map { EcuMessage(it.first, it.second) }, problems, headersMissing, frames.size)
        }
        if (headersMissing) {
            // Without headers the PCI byte is hidden for single frames; take each line as a message.
            return ParsedReply(frames.map { EcuMessage(it.first, it.second) }, problems, true, frames.size)
        }

        val messages = mutableListOf<EcuMessage>()
        frames.groupBy({ it.first }, { it.second }).forEach { (ecu, ecuFrames) ->
            reassemble(ecu, ecuFrames, messages, problems)
        }
        return ParsedReply(messages, problems, false, frames.size)
    }

    private class Pending(val declared: Int, val data: MutableList<Int>, var nextSeq: Int)

    private fun reassemble(ecu: String, frames: List<List<Int>>, out: MutableList<EcuMessage>, problems: MutableList<String>) {
        var pending: Pending? = null
        fun finishIncomplete() {
            pending?.let { problems += "$ecu: message cut short, got ${it.data.size} of ${it.declared} bytes (frames lost)" }
            pending = null
        }
        for (frame in frames) {
            if (frame.isEmpty()) { problems += "$ecu: empty frame"; continue }
            val pci = frame[0]
            when (pci shr 4) {
                0x0 -> {
                    finishIncomplete()
                    val len = pci and 0x0F
                    if (len == 0 || frame.size - 1 < len) {
                        problems += "$ecu: single frame says $len bytes but carries ${frame.size - 1}"
                    } else {
                        out += EcuMessage(ecu, frame.subList(1, 1 + len))
                    }
                }
                0x1 -> {
                    finishIncomplete()
                    if (frame.size < 2) { problems += "$ecu: truncated first frame"; continue }
                    val declared = ((pci and 0x0F) shl 8) or frame[1]
                    pending = Pending(declared, frame.drop(2).toMutableList(), 1)
                }
                0x2 -> {
                    val p = pending
                    if (p == null) {
                        problems += "$ecu: continuation frame with no first frame (first frame lost)"
                        continue
                    }
                    val seq = pci and 0x0F
                    if (seq != p.nextSeq) {
                        problems += "$ecu: frame sequence jumped from ${p.nextSeq} to $seq (frames lost)"
                    }
                    p.data += frame.drop(1)
                    p.nextSeq = (seq + 1) and 0x0F
                    if (p.data.size >= p.declared) {
                        out += EcuMessage(ecu, p.data.subList(0, p.declared).toList())
                        pending = null
                    }
                }
                0x3 -> Unit // flow-control frame echoed by some adapters; not data
                else -> problems += "$ecu: unknown frame type 0x%02X".format(pci)
            }
        }
        finishIncomplete()
    }

    /** Headers-off multi-frame format: "014" then "0: ...", "1: ...", ... */
    private fun parseNumbered(lines: List<String>): ParsedReply {
        val problems = mutableListOf<String>()
        var declared: Int? = null
        val data = mutableListOf<Int>()
        var expected = 0
        var frames = 0
        val singles = mutableListOf<EcuMessage>()
        for (line in lines) {
            if (lengthLine.matches(line) && declared == null) { declared = line.toInt(16); continue }
            val m = numberedLine.matchEntire(line)
            if (m == null) {
                toBytes(line.split(Regex("\\s+")))?.let { singles += EcuMessage("???", it) }
                    ?: run { problems += "Unreadable line: \"$line\"" }
                continue
            }
            frames++
            val idx = m.groupValues[1].toInt(16)
            if (idx != expected) problems += "Frame index jumped from $expected to $idx (frames lost)"
            expected = (idx + 1) and 0x0F
            val bytes = toBytes(m.groupValues[2].split(Regex("\\s+")))
            if (bytes == null) problems += "Unreadable line: \"$line\"" else data += bytes
        }
        val messages = mutableListOf<EcuMessage>()
        if (declared != null) {
            if (data.size < declared) problems += "Message cut short, got ${data.size} of $declared bytes (frames lost)"
            messages += EcuMessage("???", data.take(declared))
        }
        messages += singles
        return ParsedReply(messages, problems, headersMissing = true, frameCount = frames + singles.size)
    }

    private fun toBytes(tokens: List<String>): List<Int>? {
        val out = ArrayList<Int>(tokens.size)
        for (t in tokens) {
            if (t.isEmpty()) continue
            if (t.length != 2) return null
            out += t.toIntOrNull(16) ?: return null
        }
        return out
    }
}
