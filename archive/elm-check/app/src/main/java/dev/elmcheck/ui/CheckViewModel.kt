package dev.elmcheck.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.elmcheck.android.BluetoothConnector
import dev.elmcheck.android.PairedDevice
import dev.elmcheck.android.WifiConnector
import dev.elmcheck.obd.AdapterChecker
import dev.elmcheck.obd.CheckConfig
import dev.elmcheck.obd.CheckResult
import dev.elmcheck.obd.ElmSession
import dev.elmcheck.obd.ElmTransport
import dev.elmcheck.obd.FakeElm
import dev.elmcheck.obd.Report
import dev.elmcheck.obd.ScanEntry
import dev.elmcheck.obd.Scanner
import dev.elmcheck.obd.Sample
import dev.elmcheck.obd.Status
import dev.elmcheck.obd.Watcher
import dev.elmcheck.obd.toText
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface Target {
    val label: String
    data class Simulator(val profile: FakeElm.Profile) : Target {
        override val label = when (profile) {
            FakeElm.Profile.GENUINE -> "Simulator: good adapter"
            FakeElm.Profile.BAD_CLONE -> "Simulator: bad clone"
            FakeElm.Profile.SLOW_CLONE -> "Simulator: clone that needs spaced frames"
            FakeElm.Profile.FIVE_FRAME_CLONE -> "Simulator: clone that holds five frames"
        }
    }
    data class Bluetooth(val device: PairedDevice) : Target { override val label = "Bluetooth: ${device.name}" }
    data class Wifi(val host: String, val port: Int) : Target { override val label = "Wi-Fi: $host:$port" }
}

data class UiState(
    val target: Target = Target.Simulator(FakeElm.Profile.GENUINE),
    val paired: List<PairedDevice> = emptyList(),
    val running: Boolean = false,
    val progress: String? = null,
    val results: List<CheckResult> = emptyList(),
    val report: Report? = null,
    val error: String? = null,
    val shareText: String? = null,
    val savedTo: String? = null,
    /** Requests already done in an unfinished scan, or null if there is none to resume. */
    val scanDone: Int? = null,
    /** True while a watch is logging; the screen then offers a button to mark a moment. */
    val watching: Boolean = false,
    val marks: Int = 0,
)

class CheckViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state
    private var job: Job? = null

    private val reportsDir get() = File(getApplication<Application>().getExternalFilesDir(null), "reports").apply { mkdirs() }

    /** Results of a scan that has not finished, one request per line, so it can be resumed. */
    private val scanFile get() = File(reportsDir, "scan-partial.csv")

    private fun loadScan(): List<ScanEntry> =
        runCatching { scanFile.readLines().mapNotNull(ScanEntry::fromCsv) }.getOrDefault(emptyList())

    init { _state.update { it.copy(scanDone = loadScan().size.takeIf { n -> n > 0 }) } }

    fun select(target: Target) = _state.update { it.copy(target = target) }

    fun loadPaired() = _state.update { it.copy(paired = BluetoothConnector.pairedDevices(getApplication())) }

    fun stop() { job?.cancel() }

    /**
     * Writes the report to the app's own folder on shared storage, as a dated file and as latest.txt.
     * Returns the dated file's path, or null if it could not be written.
     */
    private fun save(text: String, kind: String = "elm-check", latest: String = "latest.txt"): String? = runCatching {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(reportsDir, "$kind-$stamp.txt")
        file.writeText(text)
        File(reportsDir, latest).writeText(text)
        file.absolutePath
    }.getOrNull()

    private suspend fun connect(target: Target): ElmTransport = when (target) {
        is Target.Simulator -> FakeElm(target.profile, seed = System.nanoTime())
        is Target.Bluetooth -> BluetoothConnector.connect(getApplication(), target.device.address)
        is Target.Wifi -> WifiConnector.connect(target.host, target.port)
    }

    private var watchFile: File? = null
    private var watchStart = 0L
    private var watchCycle = 0

    /** Writes a marker row into the running watch log, to note a moment such as "revved now". */
    fun mark() {
        val file = watchFile ?: return
        val n = _state.value.marks + 1
        file.appendText("${System.currentTimeMillis() - watchStart},$watchCycle,MARK,mark,$n,,0,\n")
        _state.update { it.copy(marks = n) }
    }

    /**
     * Logs the known Mode 01 values and the given Mode 21 ids to a CSV file, over and over, until
     * stopped. [blockText] is a list of two-digit hex ids such as "01 02 0C".
     */
    fun watch(blockText: String) {
        if (_state.value.running) return
        val blockIds = Watcher.parseBlocks(blockText)
        if (blockIds == null) {
            _state.update { it.copy(error = "Mode 21 ids must be two hex digits each, separated by spaces, e.g. 01 02 0C") }
            return
        }
        val target = _state.value.target
        _state.update { it.copy(running = true, progress = "Connecting", results = emptyList(), report = null, error = null, shareText = null, savedTo = null, marks = 0) }
        job = viewModelScope.launch {
            var session: ElmSession? = null
            var rows = 0
            var problem: String? = null
            try {
                val s = ElmSession(connect(target)).also { session = it }
                val scanner = Scanner(s)
                _state.update { it.copy(progress = "Finding the car") }
                scanner.prepare()?.let { throw java.io.IOException(it) }
                val watcher = Watcher(s, scanner)
                watcher.choose(blockIds)
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val file = File(reportsDir, "watch-$stamp.csv").also { it.writeText(Sample.CSV_HEADER + "\n") }
                watchFile = file
                watchStart = System.currentTimeMillis()
                watchCycle = 0
                _state.update { it.copy(watching = true, savedTo = file.absolutePath) }
                while (true) {
                    watchCycle++
                    val t0 = System.currentTimeMillis()
                    val lines = StringBuilder()
                    var rpm: Double? = null
                    watcher.cycle(watchCycle) { sample ->
                        lines.append(sample.toCsv()).append('\n')
                        rows++
                        if (sample.name == "rpm") rpm = sample.value
                    }
                    file.appendText(lines.toString())
                    val took = (System.currentTimeMillis() - t0) / 1000.0
                    _state.update {
                        it.copy(progress = "Cycle $watchCycle · %.1f s per cycle · ${watcher.pids.size} values, ${watcher.blocks.size} blocks".format(took) +
                            (rpm?.let { r -> " · %.0f rpm".format(r) } ?: ""))
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = e.message ?: e.toString()
            } finally {
                val file = watchFile
                watchFile = null
                if (file != null) {
                    runCatching { file.copyTo(File(reportsDir, "latest-watch.csv"), overwrite = true) }
                    val seconds = (System.currentTimeMillis() - watchStart) / 1000
                    val result = CheckResult(
                        "Watch", if (problem == null) Status.PASS else Status.WARN,
                        "$watchCycle cycles in $seconds s, $rows rows, ${_state.value.marks} marks",
                        listOf("Saved as ${file.name} and latest-watch.csv"),
                    )
                    _state.update { it.copy(results = listOf(result)) }
                }
                runCatching { session?.close() }
                _state.update { it.copy(running = false, watching = false, progress = null, error = problem) }
            }
        }
    }

    /**
     * Scans the engine ECU's Mode 21 and service 1A ids. Each result is written to [scanFile] as it
     * arrives, so a scan that is stopped or loses the adapter carries on from there next time.
     */
    fun scan(restart: Boolean = false) {
        if (_state.value.running) return
        val target = _state.value.target
        if (restart) scanFile.delete()
        val entries = loadScan().toMutableList()
        val total = Scanner.requests.size
        _state.update { it.copy(running = true, progress = "Connecting", results = emptyList(), report = null, error = null, shareText = null, savedTo = null) }
        job = viewModelScope.launch {
            var session: ElmSession? = null
            try {
                val s = ElmSession(connect(target)).also { session = it }
                val scanner = Scanner(s)
                _state.update { it.copy(progress = "Finding the car") }
                scanner.prepare()?.let { throw java.io.IOException(it) }
                if (entries.isEmpty()) scanFile.writeText(ScanEntry.CSV_HEADER + "\n")
                scanner.scan(entries.map { it.request }.toSet()) { e ->
                    entries += e
                    scanFile.appendText(e.toCsv() + "\n")
                    val found = entries.count { it.kind == ScanEntry.Kind.FOUND }
                    _state.update { it.copy(progress = "Asked ${e.label} · ${entries.size} of $total · $found answered", scanDone = entries.size) }
                }
                val text = "Target: ${target.label}\n" + Scanner.report(entries, s.transcript())
                val found = entries.filter { it.kind == ScanEntry.Kind.FOUND }
                val short = found.count { !it.complete }
                val result = CheckResult(
                    "Scan: Mode 21 and service 1A",
                    if (short > 0) Status.WARN else Status.PASS,
                    "${found.size} ids answered" + if (short > 0) "; $short cut short by the adapter" else "",
                    found.map { e -> "${e.label} → ${e.declared} bytes" + if (e.complete) "" else ", first ${e.data.size} read" },
                )
                val saved = save(text, "scan", "latest-scan.txt")
                File(reportsDir, "latest-scan.csv").writeText(ScanEntry.CSV_HEADER + "\n" + entries.joinToString("\n") { it.toCsv() } + "\n")
                scanFile.delete()
                _state.update { it.copy(results = listOf(result), shareText = text, savedTo = saved, scanDone = null) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(error = "Scan stopped at ${entries.size} of $total. It can be resumed.") }
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = "${e.message ?: e} (${entries.size} of $total done; the scan can be resumed)") }
            } finally {
                runCatching { session?.close() }
                _state.update { it.copy(running = false, progress = null, scanDone = loadScan().size.takeIf { n -> n > 0 }) }
            }
        }
    }

    fun run() {
        if (_state.value.running) return
        val target = _state.value.target
        _state.update { it.copy(running = true, progress = "Connecting", results = emptyList(), report = null, error = null, shareText = null, savedTo = null) }
        job = viewModelScope.launch {
            var session: ElmSession? = null
            try {
                val s = ElmSession(connect(target)).also { session = it }
                val config = if (target is Target.Simulator) CheckConfig(speedTestMs = 5_000) else CheckConfig()
                val report = AdapterChecker(
                    s, config,
                    onProgress = { p -> _state.update { it.copy(progress = p) } },
                    onResult = { r -> _state.update { it.copy(results = it.results + r) } },
                ).run()
                val text = "Target: ${target.label}\n" + report.toText(s.transcript())
                _state.update { it.copy(report = report, shareText = text, savedTo = save(text)) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                val text = session?.let { s -> "Target: ${target.label}\nStopped before finishing\n\n" + s.transcript() }
                _state.update { it.copy(error = "Stopped", shareText = text, savedTo = text?.let(::save)) }
                throw e
            } catch (e: Exception) {
                val text = session?.let { s -> "Target: ${target.label}\nError: ${e.message}\n\n" + s.transcript() }
                _state.update { it.copy(error = e.message ?: e.toString(), shareText = text, savedTo = text?.let(::save)) }
            } finally {
                runCatching { session?.close() }
                _state.update { it.copy(running = false, progress = null) }
            }
        }
    }
}
