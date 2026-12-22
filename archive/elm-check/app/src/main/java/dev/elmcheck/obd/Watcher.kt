package dev.elmcheck.obd

import java.io.IOException

/** A standard Mode 01 value we know how to turn into a number. [a] and [b] are its first two data bytes. */
data class Pid(val id: Int, val name: String, val unit: String, val decode: (a: Int, b: Int) -> Double) {
    val request get() = "01%02X".format(id)
}

/** One reading taken while watching: a decoded Mode 01 value, or the raw bytes of a Mode 21 block. */
data class Sample(
    val atMs: Long,
    val cycle: Int,
    val request: String,
    val name: String,
    val value: Double?,
    val unit: String,
    val declared: Int,
    val data: List<Int>,
) {
    fun toCsv() = listOf(
        atMs, cycle, request, name, value?.let { "%.2f".format(it) } ?: "", unit, declared,
        data.joinToString(" ") { "%02X".format(it) },
    ).joinToString(",")

    companion object {
        const val CSV_HEADER = "t_ms,cycle,request,name,value,unit,declared_bytes,data"
    }
}

/**
 * Repeatedly reads a set of standard Mode 01 values and Mode 21 blocks from the engine ECU, so that
 * bytes in the blocks can later be matched against values whose meaning is known.
 * Read-only: every request goes through [ReadOnlyGuard].
 */
class Watcher(
    private val s: ElmSession,
    private val scanner: Scanner,
    private val now: () -> Long = System::currentTimeMillis,
) {
    var pids: List<Pid> = emptyList()
        private set
    var blocks: List<String> = emptyList()
        private set
    private var start = 0L

    /** Asks the ECU which Mode 01 values it supports (ranges 01–20, 21–40, 41–60). */
    suspend fun supportedPids(): Set<Int> {
        val out = mutableSetOf<Int>()
        for (base in listOf(0x00, 0x20, 0x40)) {
            val e = scanner.read("01%02X".format(base))
            if (e.kind != ScanEntry.Kind.FOUND || e.data.size < 6) break
            val bits = e.data.drop(2).take(4)
            for (i in 0 until 32) if (bits[i / 8] and (0x80 shr (i % 8)) != 0) out += base + i + 1
            if (base + 0x20 !in out) break
        }
        return out
    }

    /** Chooses what to watch: the known values this ECU supports, and the given Mode 21 ids. */
    suspend fun choose(blockIds: List<Int>) {
        val supported = supportedPids()
        pids = knownPids.filter { it.id in supported }
        blocks = blockIds.map { "21%02X".format(it) }
        start = now()
    }

    /**
     * Reads everything once. On the first cycle, anything that does not answer is dropped from later
     * cycles. Throws if the adapter stops answering.
     */
    suspend fun cycle(n: Int, onSample: suspend (Sample) -> Unit) {
        var errors = 0
        val deadPids = mutableListOf<Pid>()
        val deadBlocks = mutableListOf<String>()
        suspend fun read(request: String): ScanEntry {
            val e = scanner.read(request)
            errors = if (e.kind == ScanEntry.Kind.ERROR) errors + 1 else 0
            if (errors >= Scanner.MAX_ERRORS_IN_A_ROW) throw IOException("Adapter stopped answering (${e.note})")
            return e
        }
        for (p in pids) {
            val e = read(p.request)
            if (e.kind == ScanEntry.Kind.FOUND && e.data.size >= 3) {
                val value = p.decode(e.data[2], e.data.getOrElse(3) { 0 })
                onSample(Sample(now() - start, n, p.request, p.name, value, p.unit, e.declared, e.data))
            } else if (n == 1) deadPids += p
        }
        for (b in blocks) {
            val e = read(b)
            if (e.kind == ScanEntry.Kind.FOUND) {
                onSample(Sample(now() - start, n, b, "", null, "", e.declared, e.data))
            } else if (n == 1) deadBlocks += b
        }
        pids = pids - deadPids.toSet()
        blocks = blocks - deadBlocks.toSet()
        if (pids.isEmpty() && blocks.isEmpty()) throw IOException("Nothing chosen to watch answered")
    }

    companion object {
        /** Mode 21 ids that looked like live data in the scan of 2026-12-12. */
        const val DEFAULT_BLOCKS = "01 02 03 04 05 06 07 0C 0E 26 27 F1"

        /** Standard values worth logging against, with the usual SAE J1979 scaling. */
        val knownPids = listOf(
            Pid(0x0C, "rpm", "rpm") { a, b -> (a * 256 + b) / 4.0 },
            Pid(0x0D, "speed", "km/h") { a, _ -> a.toDouble() },
            Pid(0x04, "engine_load", "%") { a, _ -> a * 100 / 255.0 },
            Pid(0x11, "throttle", "%") { a, _ -> a * 100 / 255.0 },
            Pid(0x49, "pedal", "%") { a, _ -> a * 100 / 255.0 },
            Pid(0x10, "air_flow", "g/s") { a, b -> (a * 256 + b) / 100.0 },
            Pid(0x0B, "manifold_pressure", "kPa") { a, _ -> a.toDouble() },
            Pid(0x23, "rail_pressure", "kPa") { a, b -> (a * 256 + b) * 10.0 },
            Pid(0x05, "coolant_temp", "C") { a, _ -> a - 40.0 },
            Pid(0x0F, "intake_temp", "C") { a, _ -> a - 40.0 },
            Pid(0x5C, "oil_temp", "C") { a, _ -> a - 40.0 },
            Pid(0x2C, "egr_commanded", "%") { a, _ -> a * 100 / 255.0 },
            Pid(0x42, "module_voltage", "V") { a, b -> (a * 256 + b) / 1000.0 },
            Pid(0x5E, "fuel_rate", "L/h") { a, b -> (a * 256 + b) / 20.0 },
        )

        /** Parses "01 02 0C" or "01,02,0c" into ids; null if any item is not a two-digit hex id. */
        fun parseBlocks(text: String): List<Int>? {
            val items = text.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
            return items.map { if (it.length == 2) it.toIntOrNull(16) ?: return null else return null }.distinct()
        }
    }
}
