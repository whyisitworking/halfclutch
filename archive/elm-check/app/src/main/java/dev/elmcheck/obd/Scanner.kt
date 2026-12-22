package dev.elmcheck.obd

import kotlinx.coroutines.delay
import java.io.IOException

/** What one scanned request came back with. */
data class ScanEntry(
    val request: String,
    val kind: Kind,
    /** Length the ECU declared for the reply, including the reply's own two id bytes. */
    val declared: Int = 0,
    /** The bytes actually read; shorter than [declared] when the adapter cut the reply short. */
    val data: List<Int> = emptyList(),
    val note: String = "",
) {
    enum class Kind { FOUND, REFUSED, SILENT, ERROR }

    val complete get() = kind == Kind.FOUND && data.size >= declared
    val label get() = request.chunked(2).joinToString(" ")
    val hex get() = data.joinToString(" ") { "%02X".format(it) }

    fun toCsv() = listOf(request, kind.name, declared, data.size, hex, note.replace(",", ";")).joinToString(",")

    companion object {
        const val CSV_HEADER = "request,result,declared_bytes,read_bytes,data,note"

        fun fromCsv(line: String): ScanEntry? {
            val f = line.split(",")
            if (f.size < 6) return null
            val kind = Kind.entries.firstOrNull { it.name == f[1] } ?: return null
            val data = f[4].split(" ").filter { it.isNotEmpty() }.map { it.toIntOrNull(16) ?: return null }
            return ScanEntry(f[0], kind, f[2].toIntOrNull() ?: return null, data, f[5])
        }
    }
}

/**
 * Asks the engine ECU (7E0) for every KWP2000 Mode 21 local id and every service 1A identification
 * option, and records which ones exist, how long each reply is, and the bytes that came back.
 *
 * Read-only: every request goes through [ReadOnlyGuard]. Works with adapters that cut long replies
 * short: the first frame still gives the full length, and the bytes that did arrive are kept.
 */
class Scanner(
    private val s: ElmSession,
    private val paceMs: Long = 50,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    /** True once a reply came back short and the adapter was told to stop each reply after a block of four frames. */
    var shortBlocks = false
        private set

    /** Resets the adapter and connects to the engine ECU. Returns what went wrong, or null if ready. */
    suspend fun prepare(): String? {
        val banner = s.at("ATZ", 5000)
        if (!banner.contains("ELM", ignoreCase = true)) return "No ELM327 banner after reset"
        listOf("ATE0", "ATL0", "ATS1", "ATAT1").forEach { s.at(it) }
        if (!s.at("ATH1").contains("OK")) return "Adapter refused ATH1 (show headers)"
        s.at("ATSP0")
        val hello = s.request("0100", 15_000)
        if (hello.kind != ReplyKind.DATA) return "Car didn't answer. Is the ignition on?"
        val code = s.at("ATDPN").removePrefix("A").trim().take(1)
        if (code != "6" && code != "8") return "The scan only supports 11-bit CAN; this car uses protocol $code"
        s.bus = Bus.CAN_11
        s.at("ATSH7E0"); s.at("ATCRA7E8")
        return null
    }

    /**
     * Sends every request not in [done], in order, calling [onEntry] after each.
     * Throws if the adapter stops answering, so a later run can resume from what was saved.
     */
    suspend fun scan(done: Set<String> = emptySet(), onEntry: suspend (ScanEntry) -> Unit) {
        var errorsInARow = 0
        try {
            for (request in requests) {
                if (request in done) continue
                val entry = read(request)
                errorsInARow = if (entry.kind == ScanEntry.Kind.ERROR) errorsInARow + 1 else 0
                if (errorsInARow >= MAX_ERRORS_IN_A_ROW) throw IOException("Adapter stopped answering (${entry.note})")
                onEntry(entry)
                sleep(paceMs)
            }
        } finally {
            finish()
        }
    }

    /** Puts the adapter's flow control back to its default. */
    suspend fun finish() {
        if (shortBlocks) s.at("ATFCSM0")
    }

    /**
     * The adapter can't hold the whole reply anyway, so ask the ECU for one block of four frames.
     * The same bytes arrive, but the adapter answers straight away instead of waiting out a timeout.
     */
    private suspend fun useShortBlocks() {
        val ok = listOf("ATFCSH7E0", "ATFCSD300400", "ATFCSM1").all { s.at(it).contains("OK") }
        if (ok) shortBlocks = true else s.at("ATFCSM0")
    }

    /**
     * One request, one result. If the ECU first said "please wait" (7F xx 78) and the reply then came
     * back missing or short, asks once more with the adapter's longest timeout and keeps the better result.
     */
    suspend fun read(request: String): ScanEntry {
        var (entry, waited) = once(request)
        if (waited && !entry.complete) {
            s.at("ATAT0"); s.at("ATSTFF")
            val again = once(request).first
            s.at("ATST32"); s.at("ATAT1")
            if (again.kind == ScanEntry.Kind.FOUND && again.data.size >= entry.data.size) entry = again
        }
        if (entry.kind == ScanEntry.Kind.FOUND && !entry.complete && !shortBlocks) useShortBlocks()
        return entry
    }

    private suspend fun once(request: String): Pair<ScanEntry, Boolean> {
        val r = s.request(request, 3000)
        val waited = r.lines.any { pendingLine.containsMatchIn(it) }
        return when (r.kind) {
            ReplyKind.NO_DATA -> ScanEntry(request, ScanEntry.Kind.SILENT)
            ReplyKind.DATA -> assemble(request, r.lines)
            else -> ScanEntry(request, ScanEntry.Kind.ERROR, note = r.errorText ?: r.kind.name)
        } to waited
    }

    companion object {
        const val MAX_ERRORS_IN_A_ROW = 5
        private val pendingLine = Regex("^[0-9A-Fa-f]{3} 03 7F [0-9A-Fa-f]{2} 78")

        /** Mode 21 local ids 00–FF, then service 1A identification options 80–9F. */
        val requests: List<String> =
            (0x00..0xFF).map { "21%02X".format(it) } + (0x80..0x9F).map { "1A%02X".format(it) }

        /**
         * Puts the reply's frames together, keeping whatever arrived in order. Unlike [ResponseParser],
         * a reply that stops early is not an error here: it is reported as found, with fewer bytes read.
         */
        fun assemble(request: String, lines: List<String>): ScanEntry {
            val service = request.take(2).toInt(16)
            val frames = lines.map { it.trim().split(Regex("\\s+")) }
                .filter { it.size >= 2 && it[0].length == 3 }
                .mapNotNull { t -> t.drop(1).map { it.toIntOrNull(16) ?: return@mapNotNull null } }
            var declared = 0
            var data: MutableList<Int>? = null
            var nextSeq = 1
            for (f in frames) {
                val pci = f[0]
                when (pci shr 4) {
                    0 -> {
                        val payload = f.drop(1).take(pci and 0x0F)
                        if (payload.size >= 3 && payload[0] == 0x7F && payload[1] == service) {
                            if (payload[2] == 0x78) continue // "please wait", the real reply follows
                            return ScanEntry(request, ScanEntry.Kind.REFUSED, note = AdapterChecker.nrcName(payload[2]))
                        }
                        if (payload.isNotEmpty() && payload[0] == service + 0x40) {
                            return ScanEntry(request, ScanEntry.Kind.FOUND, payload.size, payload)
                        }
                    }
                    1 -> if (data == null && f.size >= 3 && f[2] == service + 0x40) {
                        declared = ((pci and 0x0F) shl 8) or f[1]
                        data = f.drop(2).toMutableList()
                    }
                    2 -> if (data != null) {
                        if (pci and 0x0F != nextSeq and 0x0F) break
                        data += f.drop(1)
                        nextSeq++
                    }
                }
            }
            val got = data ?: return ScanEntry(request, ScanEntry.Kind.ERROR, note = "unreadable reply")
            return ScanEntry(request, ScanEntry.Kind.FOUND, declared, got.take(declared))
        }

        fun report(entries: List<ScanEntry>, transcript: String? = null): String = buildString {
            val found = entries.filter { it.kind == ScanEntry.Kind.FOUND }
            appendLine("ELM Check scan")
            appendLine("Engine ECU (7E0): Mode 21 ids 00–FF and service 1A options 80–9F")
            appendLine("${entries.size} of ${requests.size} requests sent; ${found.size} answered with data")
            val short = found.count { !it.complete }
            if (short > 0) appendLine("Cut short by the adapter: $short (the full length is still known)")
            appendLine()
            appendLine("Answered")
            found.forEach { e ->
                val size = if (e.complete) "${e.declared} bytes" else "${e.declared} bytes, first ${e.data.size} read"
                appendLine("  ${e.label}  $size")
                appendLine("      ${e.hex}")
            }
            appendLine()
            appendLine("Not answered")
            entries.filter { it.kind == ScanEntry.Kind.REFUSED }.groupBy { it.note }.forEach { (why, list) ->
                appendLine("  ${list.size} refused, $why: ${ranges(list)}")
            }
            entries.filter { it.kind == ScanEntry.Kind.SILENT }.takeIf { it.isNotEmpty() }
                ?.let { appendLine("  ${it.size} no reply: ${ranges(it)}") }
            entries.filter { it.kind == ScanEntry.Kind.ERROR }.takeIf { it.isNotEmpty() }
                ?.let { appendLine("  ${it.size} errors: ${it.joinToString { e -> "${e.label} (${e.note})" }}") }
            appendLine()
            appendLine("No session-change, security-access or write requests were sent (read-only).")
            if (transcript != null) {
                appendLine()
                appendLine("Raw transcript")
                appendLine(transcript)
            }
        }

        /** "21 06–21 0F, 21 12" style list of requests, joining consecutive ids. */
        private fun ranges(list: List<ScanEntry>): String {
            val out = mutableListOf<String>()
            var start: ScanEntry? = null
            var prev: ScanEntry? = null
            fun flush() {
                val a = start ?: return
                val b = prev!!
                out += if (a == b) a.label else "${a.label}–${b.label}"
            }
            for (e in list) {
                val p = prev
                val follows = p != null && p.request.take(2) == e.request.take(2) &&
                    e.request.drop(2).toInt(16) == p.request.drop(2).toInt(16) + 1
                if (!follows) { flush(); start = e }
                prev = e
            }
            flush()
            return out.joinToString(", ")
        }
    }
}
