package dev.elmcheck.obd

enum class Status { PASS, WARN, FAIL, SKIP }

data class CheckResult(
    val title: String,
    val status: Status,
    val summary: String,
    val details: List<String> = emptyList(),
)

enum class Verdict(val headline: String) {
    GOOD("This adapter can do Mode 21/22 reads on this car"),
    ADAPTER_OK_CAR_SILENT("Adapter looks fine, but the car refused or ignored the extended requests tried"),
    GOOD_WITH_WORKAROUND("This adapter can do Mode 21/22 reads on this car, but only with a workaround (see Extended data)"),
    BAD("This adapter is not reliable for Mode 21/22 reads"),
    NO_CAR("Could not talk to the car"),
}

data class Report(
    val adapterId: String,
    val protocol: String,
    val results: List<CheckResult>,
    val verdict: Verdict,
    val extendedServices: List<String>,
    val requestsPerSecond: Double?,
)

data class CheckConfig(
    val speedTestMs: Long = 20_000,
    val multiFrameRepeats: Int = 15,
)

/**
 * Runs the adapter checks in order. Read-only: every OBD request goes through [ReadOnlyGuard].
 * Engine ECU addressing assumes the standard OBD CAN ids 7E0 (request) / 7E8 (reply).
 */
class AdapterChecker(
    private val s: ElmSession,
    private val config: CheckConfig = CheckConfig(),
    private val now: () -> Long = System::currentTimeMillis,
    private val onProgress: (String) -> Unit = {},
    private val onResult: (CheckResult) -> Unit = {},
) {
    private val results = mutableListOf<CheckResult>()
    private var adapterId = "unknown"
    private var protocol = "unknown"
    private var acceptsBogus = false
    private var extendedServices = mutableListOf<String>()
    private var bestProbe: String? = null
    private var longestPositive = 0
    private var spacedSetting: FlowSetting? = null
    private var manual: ManualFlow? = null
    private val workaround get() = spacedSetting?.label ?: manual?.label
    private var multiFrameSeen = false
    private var carReached = false
    private var requestsPerSecond: Double? = null

    private fun add(r: CheckResult) { results += r; onResult(r) }
    private val isCan get() = s.bus == Bus.CAN_11 || s.bus == Bus.CAN_29

    suspend fun run(): Report {
        onProgress("Resetting adapter")
        val reset = checkReset()
        add(reset)
        if (reset.status == Status.FAIL) return finish(Verdict.BAD, skipRest = true)

        onProgress("Reading adapter identity")
        add(checkIdentity())
        onProgress("Sending a made-up command")
        add(checkRejectsBogus())

        onProgress("Finding the car's protocol (can take ~10 s)")
        val proto = checkProtocol()
        add(proto)
        if (proto.status == Status.FAIL) return finish(if (carReached) Verdict.BAD else Verdict.NO_CAR, skipRest = true)

        onProgress("Reading VIN (multi-frame reply)")
        add(checkVin())
        onProgress("Testing ECU addressing (AT SH / AT CRA)")
        add(checkAddressing())
        onProgress("Testing flow-control commands")
        add(checkFlowControl())
        onProgress("Trying Mode 21 / 22 / 1A requests on the engine ECU")
        val ext = checkExtended()
        add(ext)
        onProgress("Speed and stability run")
        add(checkStability())

        val anyFail = results.any { it.status == Status.FAIL }
        val verdict = when {
            anyFail -> Verdict.BAD
            ext.status == Status.PASS -> Verdict.GOOD
            workaround != null -> Verdict.GOOD_WITH_WORKAROUND
            else -> Verdict.ADAPTER_OK_CAR_SILENT
        }
        return finish(verdict, skipRest = false)
    }

    private fun finish(verdict: Verdict, skipRest: Boolean): Report {
        if (skipRest) {
            listOf(
                "Adapter identity", "Rejects made-up commands", "Car protocol", "Multi-frame reply (VIN)",
                "ECU addressing", "Flow control", "Extended data (Mode 21/22)", "Speed and stability",
            ).filter { t -> results.none { it.title == t } }
                .forEach { add(CheckResult(it, Status.SKIP, "Skipped: an earlier check failed")) }
        }
        return Report(adapterId, protocol, results.toList(), verdict, extendedServices.distinct(), requestsPerSecond)
    }

    // 1 ─────────────────────────────────────────────────────────────────────
    private suspend fun checkReset(): CheckResult {
        val z = s.at("ATZ", 5000)
        val banner = z.split("|").firstOrNull { it.contains("ELM", ignoreCase = true) }
        if (banner == null) {
            return CheckResult("Adapter reset", Status.FAIL,
                "No ELM327 banner after ATZ — not connected, or not an ELM327-compatible adapter",
                listOf("ATZ → $z"))
        }
        adapterId = banner
        val setup = listOf("ATE0", "ATL0", "ATS1", "ATH1", "ATAT1")
        val bad = setup.map { it to s.at(it) }.filterNot { it.second.contains("OK") }
        val details = listOf("ATZ → $banner") + bad.map { "${it.first} → ${it.second}" }
        return when {
            bad.any { it.first == "ATH1" } -> CheckResult("Adapter reset", Status.FAIL,
                "Adapter refused ATH1 (show headers); can't tell which ECU answered", details)
            bad.isNotEmpty() -> CheckResult("Adapter reset", Status.WARN,
                "Reports \"$banner\" but refused: ${bad.joinToString { it.first }}", details)
            else -> CheckResult("Adapter reset", Status.PASS, "Reports \"$banner\"; basic setup accepted", details)
        }
    }

    // 2 ─────────────────────────────────────────────────────────────────────
    private suspend fun checkIdentity(): CheckResult {
        val ati = s.at("ATI")
        val desc = s.at("AT@1")
        val rv = s.at("ATRV")
        val volts = Regex("([0-9]+\\.?[0-9]*)\\s*V", RegexOption.IGNORE_CASE).find(rv)?.groupValues?.get(1)?.toDoubleOrNull()
        val details = listOf("ATI → $ati", "AT@1 → $desc", "ATRV → $rv")
        return when {
            volts == null -> CheckResult("Adapter identity", Status.WARN, "Could not read battery voltage (ATRV)", details)
            volts < 11.0 -> CheckResult("Adapter identity", Status.WARN,
                "Battery reads %.1f V — ignition off, weak battery, or the adapter misreads voltage".format(volts), details)
            else -> CheckResult("Adapter identity", Status.PASS, "Battery %.1f V".format(volts), details)
        }
    }

    // 3 ─────────────────────────────────────────────────────────────────────
    private suspend fun checkRejectsBogus(): CheckResult {
        val reply = s.at("ATXJ")
        acceptsBogus = reply.contains("OK")
        return if (acceptsBogus) {
            CheckResult("Rejects made-up commands", Status.WARN,
                "Answered OK to a command that doesn't exist, so its OKs mean nothing. Later checks test behaviour instead.",
                listOf("ATXJ → $reply"))
        } else {
            CheckResult("Rejects made-up commands", Status.PASS, "Correctly answered \"$reply\" to a made-up command",
                listOf("ATXJ → $reply"))
        }
    }

    // 4 ─────────────────────────────────────────────────────────────────────
    private suspend fun checkProtocol(): CheckResult {
        s.at("ATSP0")
        val r = s.request("0100", 15_000)
        val dpn = s.at("ATDPN").removePrefix("A").trim()
        val code = dpn.take(1)
        protocol = protocolNames[code] ?: "unknown ($dpn)"
        s.bus = when (code) {
            "6", "8" -> Bus.CAN_11
            "7", "9" -> Bus.CAN_29
            "3", "4", "5" -> Bus.KLINE
            else -> Bus.UNKNOWN
        }
        if (r.kind != ReplyKind.DATA) {
            return CheckResult("Car protocol", Status.FAIL,
                "Car didn't answer 0100 (${r.errorText ?: r.kind.name}). Is the ignition ON and the adapter fully plugged in?",
                listOf("0100 → ${r.lines.joinToString(" | ")}"))
        }
        carReached = true
        val reparsed = ResponseParser.parse(r.lines, s.bus)
        val ecus = reparsed.messages.map { it.ecu }.distinct()
        val details = listOf("Protocol: $protocol", "ECUs answering 0100: ${ecus.joinToString()}") +
            r.lines.map { "  $it" }
        return if (reparsed.headersMissing) {
            CheckResult("Car protocol", Status.FAIL, "$protocol, but replies have no headers although ATH1 was accepted", details)
        } else {
            CheckResult("Car protocol", Status.PASS, "$protocol; ${ecus.size} ECU(s) answered", details)
        }
    }

    // 5 ─────────────────────────────────────────────────────────────────────
    private suspend fun checkVin(): CheckResult {
        val title = "Multi-frame reply (VIN)"
        val r = s.request("0902", 5000)
        val details = mutableListOf("0902 → ${r.lines.joinToString(" | ")}")
        if (r.kind == ReplyKind.NO_DATA) {
            return CheckResult(title, Status.SKIP,
                "Car doesn't report VIN on Mode 09. Multi-frame handling is tested again in the extended check.", details)
        }
        if (r.kind != ReplyKind.DATA) return CheckResult(title, Status.FAIL, "Adapter error: ${r.errorText}", details)
        details += r.problems
        if (r.problems.isNotEmpty()) {
            return CheckResult(title, Status.FAIL, "Adapter lost or mangled frames: ${r.problems.first()}", details)
        }
        val vinBytes = if (s.bus == Bus.KLINE) {
            r.messages.filter { it.data.size >= 7 && it.data[0] == 0x49 && it.data[1] == 0x02 }
                .sortedBy { it.data[2] }.flatMap { it.data.takeLast(4) }
        } else {
            r.messages.firstOrNull { it.data.size > 3 && it.data[0] == 0x49 && it.data[1] == 0x02 }?.data?.drop(3) ?: emptyList()
        }
        val vin = vinBytes.filter { it != 0 }.map { it.toChar() }.joinToString("")
        details += "Decoded VIN: \"$vin\""
        if (isCan) multiFrameSeen = true
        return if (Regex("[A-HJ-NPR-Z0-9]{17}").matches(vin)) {
            CheckResult(title, Status.PASS, "VIN $vin reassembled cleanly from ${r.parsed.frameCount} frames", details)
        } else {
            CheckResult(title, Status.FAIL, "Reply reassembled but VIN is not 17 valid characters (\"$vin\")", details)
        }
    }

    // 6 ─────────────────────────────────────────────────────────────────────
    private suspend fun checkAddressing(): CheckResult {
        val title = "ECU addressing"
        if (s.bus != Bus.CAN_11) {
            return CheckResult(title, Status.SKIP, "Only tested on 11-bit CAN; this car uses $protocol")
        }
        val details = mutableListOf<String>()

        // a) talk to the engine only
        s.at("ATSH7E0"); s.at("ATCRA7E8")
        val a = s.request("0100")
        val aEcus = a.messages.map { it.ecu }.distinct()
        details += "SH 7E0 + CRA 7E8, 0100 → replies from: ${aEcus.ifEmpty { listOf(a.kind.name) }}"

        // b) address an id that normally doesn't exist; the engine must NOT answer
        s.at("ATAR"); s.at("ATSH7E5")
        val b = s.request("0100", 1500)
        val bEcus = b.messages.map { it.ecu }.distinct()
        details += "SH 7E5 (no such ECU), 0100 → ${bEcus.ifEmpty { listOf(b.kind.name) }}"
        val shIgnored = "7E8" in bEcus

        // c) receive filter for an id nobody sends from; nothing should come through
        s.at("ATSH7DF"); s.at("ATCRA7EF")
        val c = s.request("0100", 1500)
        val cEcus = c.messages.map { it.ecu }.distinct()
        details += "CRA 7EF (filter everything), 0100 → ${cEcus.ifEmpty { listOf(c.kind.name) }}"
        val craIgnored = cEcus.isNotEmpty()
        s.at("ATAR")

        return when {
            shIgnored -> CheckResult(title, Status.FAIL,
                "Ignores AT SH: the engine answered a request meant for another ECU. It can't address modules individually.", details)
            "7E8" !in aEcus -> CheckResult(title, Status.FAIL, "Engine ECU didn't answer when addressed directly (7E0)", details)
            craIgnored || aEcus.size > 1 -> CheckResult(title, Status.WARN,
                "AT SH works, but the AT CRA receive filter is ignored. Usable; other ECUs' replies may mix in.", details)
            else -> CheckResult(title, Status.PASS, "AT SH and AT CRA both really work", details)
        }
    }

    // 7 ─────────────────────────────────────────────────────────────────────
    private suspend fun checkFlowControl(): CheckResult {
        val title = "Flow control"
        if (!isCan) return CheckResult(title, Status.SKIP, "Only relevant on CAN")
        val cmds = listOf("ATFCSH7E0", "ATFCSD300000", "ATFCSM1")
        val replies = cmds.map { it to s.at(it) }
        s.at("ATFCSM0")
        val details = replies.map { "${it.first} → ${it.second}" }
        val allOk = replies.all { it.second.contains("OK") }
        return when {
            allOk && acceptsBogus -> CheckResult(title, Status.WARN,
                "Said OK, but this adapter says OK to anything, so it's unproven. Only matters if default timing fails.", details)
            allOk -> CheckResult(title, Status.PASS, "Custom flow-control commands supported", details)
            else -> CheckResult(title, Status.WARN,
                "No custom flow control. Fine unless the ECU needs non-default timing.", details)
        }
    }

    // 8 ─────────────────────────────────────────────────────────────────────
    private enum class Outcome { POSITIVE, NEGATIVE, MANGLED, SILENT }

    /** Sends one extended request and records what came back. */
    private suspend fun probe(
        p: String, details: MutableList<String>, indent: String = "",
        read: suspend (String) -> ObdReply = { s.request(it, 3000) },
    ): Outcome {
        val r = read(p)
        val service = p.substring(0, 2).toInt(16)
        val msgs = r.messages.filterNot { isPending(it, service) }
        val positive = msgs.firstOrNull { it.data.isNotEmpty() && it.data[0] == service + 0x40 }
        val negative = msgs.firstOrNull { it.data.size >= 3 && it.data[0] == 0x7F && it.data[1] == service }
        return when {
            r.problems.isNotEmpty() -> {
                details += "$indent✗ $p → reply mangled: ${r.problems.first()}"
                Outcome.MANGLED
            }
            positive != null -> {
                extendedServices += serviceName(service)
                val multi = r.parsed.frameCount > 1
                if (multi && isCan) multiFrameSeen = true
                if (positive.data.size > longestPositive) { longestPositive = positive.data.size; bestProbe = p }
                details += "$indent✓ $p → ${positive.data.size} bytes" + (if (multi) " in ${r.parsed.frameCount} frames" else "")
                Outcome.POSITIVE
            }
            negative != null -> {
                details += "$indent· $p → ECU said no: ${nrcName(negative.data[2])}"
                Outcome.NEGATIVE
            }
            else -> {
                details += "$indent· $p → ${r.errorText ?: r.kind.name}"
                Outcome.SILENT
            }
        }
    }

    /**
     * Retries mangled requests with our own flow-control frame, asking the ECU to pause between
     * frames. Flow control is part of ISO-TP transport, not a diagnostic service, so this is still
     * read-only. Returns the first setting under which every retry came back clean, left switched on.
     */
    private suspend fun retrySpaced(mangled: List<String>, details: MutableList<String>): FlowSetting? {
        for (setting in flowSettings) {
            details += "Retry with ${setting.label} (${setting.setup.joinToString(", ")}):"
            val refused = setting.setup.filterNot { s.at(it).contains("OK") }
            if (refused.isNotEmpty()) {
                details += "  adapter refused ${refused.joinToString()}"
            } else {
                var clean = true
                for (p in mangled) repeat(SPACED_RETRIES) {
                    if (probe(p, details, "  ") != Outcome.POSITIVE) clean = false
                }
                if (clean) return setting
            }
            setting.undo.forEach { s.at(it) }
        }
        return null
    }

    private suspend fun enterManual(m: ManualFlow) = m.setup.filterNot { s.at(it).contains("OK") }
    private suspend fun exitManual() = listOf("ATCAF1", "ATCFC1", "ATFCSM0").forEach { s.at(it) }

    /**
     * Reads one reply with the app doing the ISO-TP flow control: the request goes out as a raw frame,
     * then the app sends flow-control frames asking for four frames at a time until the reply is complete.
     * For adapters that can only hold a few frames per request. Needs [enterManual] first.
     *
     * Flow control is only sent after the ECU's first frame shows a positive reply to this very request.
     * That proves the adapter really sent our bytes untouched, so the flow-control frame will be too.
     */
    private suspend fun manualRead(p: String): ObdReply {
        val t0 = now()
        val n = p.length / 2
        val service = p.take(2).toInt(16)
        val first = s.rawFrame("%02X".format(n) + p + "00".repeat(7 - n), 3000)
        if (first.kind != ReplyKind.DATA) return first
        fun frames(lines: List<String>) = lines.map { it.trim().split(Regex("\\s+")) }
            .filter { it.size >= 3 && it[0].length == 3 }
            .mapNotNull { t -> t.drop(1).map { it.toIntOrNull(16) ?: return@mapNotNull null } }
        fun continuations(lines: List<String>) = frames(lines).count { it[0] shr 4 == 2 }
        val lines = first.lines.toMutableList()
        val ff = frames(lines).firstOrNull { it[0] shr 4 == 1 }
        if (ff != null && ff.size >= 3 && ff[2] == service + 0x40) {
            val total = ((ff[0] and 0x0F) shl 8) or ff[1]
            var got = 6 + 7 * continuations(lines)
            var rounds = 0
            while (got < total && rounds++ < 40) {
                val more = s.rawFrame("3004000000000000", 2000)
                val cf = if (more.kind == ReplyKind.DATA) continuations(more.lines) else 0
                if (cf == 0) break
                lines += more.lines
                got += 7 * cf
            }
        }
        return ObdReply(p, ReplyKind.DATA, lines, ResponseParser.parse(lines, s.bus), null, now() - t0)
    }

    /** Retries mangled requests with [manualRead]. Returns the variant that read everything cleanly. */
    private suspend fun retryManual(mangled: List<String>, details: MutableList<String>): ManualFlow? {
        for (m in manualFlows) {
            details += "Retry with ${m.label} (${m.setup.joinToString(", ")}):"
            val refused = enterManual(m)
            var clean = refused.isEmpty()
            if (!clean) details += "  adapter refused ${refused.joinToString()}"
            else for (p in mangled) repeat(SPACED_RETRIES) {
                if (probe(p, details, "  ", ::manualRead) != Outcome.POSITIVE) clean = false
            }
            exitManual()
            if (clean) return m
        }
        return null
    }

    private suspend fun checkExtended(): CheckResult {
        val title = "Extended data (Mode 21/22)"
        if (s.bus == Bus.CAN_11) { s.at("ATSH7E0"); s.at("ATCRA7E8") }
        val probes = listOf(
            "2101", "2102", "2103", "2104", "2105",   // KWP2000 read data by local id (older Hyundai/Kia diesels)
            "1A90",                                    // KWP2000 read ECU identification: VIN
            "22F190", "22F187", "22F189", "22F18C",    // UDS read data by id: VIN, part no., software ver., serial
        )
        val details = mutableListOf<String>()
        val outcomes = probes.associateWith { probe(it, details) }
        val positives = outcomes.count { it.value == Outcome.POSITIVE }
        val negatives = outcomes.count { it.value == Outcome.NEGATIVE }
        val mangled = outcomes.filter { it.value == Outcome.MANGLED }.keys.toList()
        if (mangled.isNotEmpty() && s.bus == Bus.CAN_11) {
            spacedSetting = retrySpaced(mangled, details)
            if (spacedSetting == null) manual = retryManual(mangled, details)
        }
        details += "No session-change, security-access or write requests were sent (read-only)."
        val fix = workaround
        return when {
            fix != null -> CheckResult(title, Status.WARN,
                "Default settings lost frames in ${mangled.size} ${if (mangled.size == 1) "reply" else "replies"}, but all read cleanly with $fix", details)
            mangled.isNotEmpty() -> CheckResult(title, Status.FAIL, "Adapter mangled ${mangled.size} extended replies (lost frames)", details)
            positives > 0 && (multiFrameSeen || !isCan) -> CheckResult(title, Status.PASS,
                "Car answered ${extendedServices.distinct().joinToString(" and ")}; replies reassembled cleanly", details)
            positives > 0 -> CheckResult(title, Status.WARN,
                "Car answered, but only with short replies, so multi-frame handling is still untested", details)
            negatives > 0 -> CheckResult(title, Status.WARN,
                "Requests reached the ECU and it replied 'no' to these ids. The adapter path works; the right ids come from a Car Scanner profile.",
                details)
            else -> CheckResult(title, Status.WARN, "ECU didn't answer any extended request", details)
        }
    }

    // 9 ─────────────────────────────────────────────────────────────────────
    private suspend fun checkStability(): CheckResult {
        val title = "Speed and stability"
        if (s.bus == Bus.CAN_11) { s.at("ATSH7E0"); s.at("ATCRA7E8") }
        var ok = 0; var noData = 0; var errors = 0
        val t0 = now()
        while (now() - t0 < config.speedTestMs) {
            val r = s.request("010C", 1000)
            when {
                r.kind == ReplyKind.DATA && r.problems.isEmpty() &&
                    r.messages.any { it.data.size >= 4 && it.data[0] == 0x41 && it.data[1] == 0x0C } -> ok++
                r.kind == ReplyKind.NO_DATA -> noData++
                else -> errors++
            }
        }
        val elapsed = (now() - t0).coerceAtLeast(1)
        val total = ok + noData + errors
        val rate = ok * 1000.0 / elapsed
        requestsPerSecond = rate
        val lossPct = if (total == 0) 100.0 else (noData + errors) * 100.0 / total
        val details = mutableListOf(
            "010C (RPM) for ${elapsed / 1000} s: $ok good, $noData NO DATA, $errors errors",
            "%.1f good replies per second; %.1f%% lost".format(rate, lossPct),
        )

        var multiBad = 0
        val probe = bestProbe
        if (probe != null) {
            var refLen: Int? = null
            val m = manual
            if (m != null) enterManual(m)
            repeat(config.multiFrameRepeats) {
                val r = if (m != null) manualRead(probe) else s.request(probe, 3000)
                val service = probe.substring(0, 2).toInt(16)
                val msg = r.messages.firstOrNull { m -> m.data.isNotEmpty() && m.data[0] == service + 0x40 }
                val len = msg?.data?.size
                if (r.problems.isNotEmpty() || len == null || (refLen != null && len != refLen)) multiBad++
                if (refLen == null) refLen = len
            }
            if (m != null) exitManual()
            details += "$probe repeated ${config.multiFrameRepeats}×: ${config.multiFrameRepeats - multiBad} clean, $multiBad bad" +
                (workaround?.let { " (with $it)" } ?: "")
        }
        details += "Logging N values gives each about %.1f samples/s".format(rate) + " ÷ N."

        return when {
            lossPct > 5 || multiBad > 0 -> CheckResult(title, Status.FAIL,
                "Drops or garbles replies (%.1f%% lost on RPM, %d bad multi-frame)".format(lossPct, multiBad), details)
            lossPct > 1 || rate < 4 -> CheckResult(title, Status.WARN,
                "Works but slow or lossy: %.1f replies/s, %.1f%% lost".format(rate, lossPct), details)
            else -> CheckResult(title, Status.PASS, "%.1f replies/s with %.1f%% loss".format(rate, lossPct), details)
        }
    }

    private fun isPending(m: EcuMessage, service: Int) =
        m.data.size >= 3 && m.data[0] == 0x7F && m.data[1] == service && m.data[2] == 0x78

    /** Adapter settings to retry under. Flow-control data is 30 = continue, then block size, then separation time. */
    data class FlowSetting(val label: String, val setup: List<String>, val undo: List<String>)

    /** A way of switching the adapter to raw frames so the app can send the flow control itself. */
    data class ManualFlow(val label: String, val setup: List<String>)

    companion object {
        const val SPACED_RETRIES = 3

        /** First with the adapter's own flow control off; then letting it start each reply with a block of four. */
        val manualFlows = listOf(
            ManualFlow("the app sending all flow control, four frames at a time", listOf("ATCAF0", "ATCFC0")),
            ManualFlow("the adapter starting each reply and the app continuing it, four frames at a time",
                listOf("ATCAF0", "ATFCSH7E0", "ATFCSD300400", "ATFCSM1")),
        )

        /** Tried in order. The first only replaces the adapter's own frame; the rest slow the ECU down. */
        private fun flow(data: String, label: String) =
            FlowSetting(label, listOf("ATFCSH7E0", "ATFCSD$data", "ATFCSM1"), listOf("ATFCSM0"))

        /**
         * Tried in order. The first replaces the adapter's own frame; the next three slow the ECU down.
         * The last two tell apart an adapter that runs out of output room (shorter lines fit more frames)
         * from one that only holds a fixed number of frames (blocks of four, each needing a new flow control).
         */
        val flowSettings = listOf(
            flow("300000", "our own flow control, no gap"),
            flow("30000A", "a 10 ms gap between frames"),
            flow("300019", "a 25 ms gap between frames"),
            flow("300032", "a 50 ms gap between frames"),
            FlowSetting("spaces off, so each frame is a shorter line", listOf("ATS0"), listOf("ATS1")),
            flow("300400", "the ECU sending four frames at a time"),
        )

        val protocolNames = mapOf(
            "1" to "SAE J1850 PWM", "2" to "SAE J1850 VPW", "3" to "ISO 9141-2 (K-line)",
            "4" to "ISO 14230-4 KWP (K-line, slow init)", "5" to "ISO 14230-4 KWP (K-line, fast init)",
            "6" to "ISO 15765-4 CAN 11-bit 500 kbit/s", "7" to "ISO 15765-4 CAN 29-bit 500 kbit/s",
            "8" to "ISO 15765-4 CAN 11-bit 250 kbit/s", "9" to "ISO 15765-4 CAN 29-bit 250 kbit/s",
            "A" to "SAE J1939",
        )

        fun serviceName(service: Int) = when (service) {
            0x21 -> "Mode 21 (KWP2000)"
            0x22 -> "Mode 22 (UDS)"
            0x1A -> "Service 1A (KWP2000 ECU id)"
            else -> "Service %02X".format(service)
        }

        fun nrcName(code: Int) = when (code) {
            0x10 -> "general reject"
            0x11 -> "service not supported"
            0x12 -> "id not supported"
            0x13 -> "wrong message length"
            0x22 -> "conditions not correct"
            0x31 -> "id out of range"
            0x33 -> "security access denied"
            0x7E, 0x7F -> "not supported in current session"
            else -> "code 0x%02X".format(code)
        } + " (0x%02X)".format(code)
    }
}

fun Report.toText(transcript: String): String = buildString {
    appendLine("ELM Check report")
    appendLine("Adapter: $adapterId")
    appendLine("Protocol: $protocol")
    appendLine("Verdict: ${verdict.headline}")
    if (extendedServices.isNotEmpty()) appendLine("Car answers: ${extendedServices.joinToString()}")
    requestsPerSecond?.let { appendLine("Speed: %.1f replies/s".format(it)) }
    appendLine()
    results.forEach { r ->
        appendLine("[${r.status}] ${r.title}: ${r.summary}")
        r.details.forEach { appendLine("    $it") }
    }
    appendLine()
    appendLine("Raw transcript")
    appendLine(transcript)
}
