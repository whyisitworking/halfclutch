package dev.cardiag.scan

import dev.cardiag.asking.Answer
import dev.cardiag.asking.VinMask
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A scan being written cannot be shared, and one being shared cannot be written to; see [ScanStore.export]. */
class ScanInUseException(id: String, why: String) : IOException("scan $id is $why")

/** All scans on storage, one folder each, plus a small file per car. Beside the drives' root, not inside it. */
class ScanStore(private val root: File, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    /** For tests: runs inside [create] once the scan is claimed. */
    internal var whileCreating: () -> Unit = {}

    /** For tests: runs inside [setAside] while the rows are being moved. */
    internal var whileSettingAside: () -> Unit = {}

    fun create(info: ScanInfo): ScanWriter {
        var id = info.startedAtMs.toString()
        var n = 1
        root.mkdirs()
        while (!File(root, id).mkdirs()) {
            if (!File(root, id).exists()) throw IOException("cannot create a folder for the scan")
            id = "${info.startedAtMs}-${++n}"
        }
        val key = key(id)
        val token = claimWriting(id, key)
        try {
            whileCreating()
            return ScanWriter(folder(id), info.copy(id = id), now, onClose = { closed(key, token) })
        } catch (e: Throwable) {
            releaseWriting(key, token)
            File(root, id).deleteRecursively()
            throw e
        }
    }

    /**
     * Opens a scan again to add to it, as after the app was killed. Throws [ScanInUseException] while the scan is being
     * exported, so nothing is appended to a copy being made. The VIN kept for it is let go: claimed first, so that
     * [knownVins] keeps nothing more for it until the writer is closed.
     */
    fun reopen(id: String): ScanWriter {
        val key = key(id)
        val token = claimWriting(id, key)
        try {
            folder(id).vinFile.delete()
            return ScanWriter(folder(id), checkNotNull(folder(id).readInfo()) { "no such scan: $id" }, now, onClose = { closed(key, token) })
        } catch (e: Throwable) {
            releaseWriting(key, token)
            throw e
        }
    }

    /** A writer of the scan closed, everything flushed: a VIN kept while it was written may be wrong, so it goes. */
    private fun closed(key: String, token: Long) {
        try { File(key, VIN_FILE).delete() } finally { releaseWriting(key, token) }
    }

    /** Returns the claim's token; only that token lets it go. */
    private fun claimWriting(id: String, key: String): Long = synchronized(IN_USE) {
        val use = IN_USE.getOrPut(key) { Use() }
        if (use.exports > 0) throw ScanInUseException(id, "being shared")
        // a writer of this run that was never closed (a test standing in for a killed app) does not stop a new one
        val token = nextToken++
        use.writer = token
        LAST_WRITER[key] = token
        token
    }

    private fun releaseWriting(key: String, token: Long) = synchronized(IN_USE) {
        val use = IN_USE[key] ?: return@synchronized
        if (use.writer == token) use.writer = 0
        if (use.writer == 0L && use.exports == 0) IN_USE.remove(key)
    }

    /** Every store on the same folder sees the same claims: they are kept by the scan folder's own path. */
    private fun key(id: String): String = File(root, id).canonicalPath

    /** Newest first; only [car]'s when given. */
    fun list(car: String? = null): List<ScanInfo> =
        root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { ScanFolder(it).readInfo() }
            .filter { car == null || it.car == car }.sortedByDescending { it.startedAtMs }

    /** Every answer kept, in the order asked. A row a crash cut short is left out. */
    fun answers(id: String): List<Answer> = folder(id).readAnswers()

    /**
     * Keeps the first [keep] answers of scan [id] in results.csv (those a resumed plan accepted, so the rest are asked
     * again rather than left in the way) and moves the rest, byte for byte, to results-set-aside.csv in the same folder.
     * Returns how many rows were moved. Call before [reopen], never while a writer of the scan is open.
     */
    fun setAside(id: String, keep: Int): Int {
        val key = key(id)
        // claimed for writing throughout, so that no export copies a half-moved pair
        val token = claimWriting(id, key)
        try {
            whileSettingAside()
            return folder(id).setAside(keep)
        } finally {
            releaseWriting(key, token)
        }
    }

    /** True if some scan of [car] passed its first check. */
    fun firstCheckPassed(car: String): Boolean = list(car).any { it.firstCheck == "passed" }

    /**
     * The key of the car whose broadcast ids are [ids]: the stored car that is most like them (Jaccard
     * similarity of at least 0.8, so a message heard late or missed does not make another car), else a
     * new one, named by the first 12 hex digits of the SHA-256 of the sorted ids joined by '-'.
     */
    fun carFor(ids: Set<Int>): String {
        knownCar(ids)?.let { return it }
        val text = ids.sorted().joinToString("-") { Integer.toHexString(it) }
        val key = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(6).joinToString("") { "%02x".format(it) }
        writeCar(key, CarFile(ids.sorted(), false))
        return key
    }

    /** Like [carFor], but only a car already stored, and nothing is written: for reading from any thread. */
    fun knownCar(ids: Set<Int>): String? {
        var best: String? = null
        var bestScore = 0.0
        for ((key, car) in cars().sortedBy { it.first }) {
            val both = car.ids.count { it in ids }
            val score = both.toDouble() / (car.ids.size + ids.size - both).coerceAtLeast(1)
            if (score >= SAME_CAR && score > bestScore) { best = key; bestScore = score }
        }
        return best
    }

    fun askingOff(car: String): Boolean = readCar(car).askingOff

    /** Turning asking on again (a new scan passed its first check) also forgets the drives that faulted. */
    fun setAskingOff(car: String, off: Boolean) =
        writeCar(car, readCar(car).let { it.copy(askingOff = off, faultDrives = if (off) it.faultDrives else 0) })

    /**
     * A drive's asking ended [offByFault] (a board fault with the bus alive), or with asking still on. Two drives in a
     * row off by fault turn asking off for the car (design §3); a drive still asking at its end starts the count again.
     */
    fun driveAsked(car: String, offByFault: Boolean) {
        val c = readCar(car)
        val n = if (offByFault) c.faultDrives + 1 else 0
        writeCar(car, c.copy(faultDrives = n, askingOff = c.askingOff || n >= FAULT_DRIVES))
    }

    private fun readCar(key: String): CarFile = try {
        json.decodeFromString<CarFile>(carFile(key).readText())
    } catch (_: IOException) {
        CarFile()
    } catch (_: IllegalArgumentException) {
        CarFile()
    }

    private fun writeCar(key: String, car: CarFile) {
        root.mkdirs()
        ScanFolder(root).writeAtomic(carFile(key), json.encodeToString(car).toByteArray())
    }

    private fun cars(): List<Pair<String, CarFile>> = root.listFiles { f -> f.isFile && f.name.startsWith("car-") && f.name.endsWith(".json") }.orEmpty()
        .map { it.name.removePrefix("car-").removeSuffix(".json").let { key -> key to readCar(key) } }

    /**
     * One zip: scan.json, results.csv, results-set-aside.csv if there is one, and raw.log (its pieces joined).
     * The car's VIN, wherever a reply holds it, is blanked in all but scan.json (which never has it). Everything
     * streams, row by row and line by line; without a VIN the files go in unchanged.
     * Never call it while a writer of scan [id] is open (as with [setAside]): it would read files being written.
     */
    fun export(id: String, to: OutputStream) {
        val key = key(id)
        synchronized(IN_USE) {
            val use = IN_USE.getOrPut(key) { Use() }
            if (use.writer != 0L) throw ScanInUseException(id, "being written")
            use.exports++ // one more export of it at once
        }
        try {
            exportUnclaimed(id, to)
        } finally {
            synchronized(IN_USE) {
                IN_USE[key]?.let { use -> use.exports--; if (use.writer == 0L && use.exports <= 0) IN_USE.remove(key) }
            }
        }
    }

    private fun exportUnclaimed(id: String, to: OutputStream) {
        val folder = folder(id)
        // the VIN is settled before anything is written, so that no file goes out unmasked
        val vin = folder.findVin() ?: VinMask.findInRawLog { folder.copyRaw(it) }
        ZipOutputStream(to).use { zip ->
            for (file in listOf(folder.infoFile, folder.resultsFile, folder.asideFile)) if (file.exists()) {
                zip.putNextEntry(ZipEntry(file.name))
                if (vin == null || file == folder.infoFile) file.inputStream().use { it.copyTo(zip) }
                else file.inputStream().use { VinMask.maskCsv(it, zip, vin) }
            }
            zip.putNextEntry(ZipEntry("raw.log"))
            if (vin == null) folder.copyRaw(zip) else VinMask.maskRawLog({ folder.copyRaw(it) }, vin, zip)
        }
    }

    /**
     * The VIN found in each stored scan, of every car, without repeats. A scan that is done or paused keeps what was found
     * in vin.txt (a whole VIN or "none"; anything else is found again). Nothing is kept, or believed, while a writer of
     * the scan is open, nor kept if one was opened since the search began; closing a writer drops what was kept.
     */
    fun knownVins(): List<ByteArray> = list().mapNotNull { vinOf(it) }.distinctBy { it.toList() }

    private fun vinOf(info: ScanInfo): ByteArray? {
        val f = folder(info.id)
        val key = key(info.id)
        val (writing, since) = synchronized(IN_USE) { ((IN_USE[key]?.writer ?: 0L) != 0L) to LAST_WRITER[key] }
        val settled = !writing && (info.status == "done" || info.status.startsWith("paused"))
        if (settled) try {
            val kept = f.vinFile.takeIf { it.exists() }?.readText()?.trim()
            if (kept == "none") return null
            if (kept != null && VinMask.isVin(kept.toByteArray(Charsets.US_ASCII))) return kept.toByteArray(Charsets.US_ASCII)
        } catch (_: IOException) { }
        val vin = f.findVin() ?: VinMask.findInRawLog { f.copyRaw(it) }
        if (settled) synchronized(IN_USE) {
            // a writer opened while this was being found: what was found may already be out of date
            if ((IN_USE[key]?.writer ?: 0L) == 0L && LAST_WRITER[key] == since) try {
                f.writeAtomic(f.vinFile, (vin?.let { String(it, Charsets.US_ASCII) } ?: "none").toByteArray())
            } catch (_: IOException) { }
        }
        return vin
    }

    private fun folder(id: String) = ScanFolder(File(root, id))
    private fun carFile(car: String) = File(root, "car-$car.json")

    private companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** Who has a scan, by its folder's path: the token of its open writer (0 for none), and how many exports at once. */
        private class Use(var writer: Long = 0, var exports: Int = 0)

        private val IN_USE = HashMap<String, Use>()
        /** The token of the latest writer claim of each scan, so a VIN found across a claim is not kept. */
        private val LAST_WRITER = HashMap<String, Long>()
        private var nextToken = 1L
        private const val VIN_FILE = "vin.txt"
        const val SAME_CAR = 0.8
        const val FAULT_DRIVES = 2
    }
}

/**
 * Writes one scan. Not thread-safe: used by one clerk thread only, so it takes no locks. Answers go
 * to the file as they come, so that killing the app loses none; the raw log and a fsync wait for
 * the five-second flush, which is driven by [now] (a clock that never jumps), not by the times of
 * the messages. After any IOException the writer has failed: every later write throws at once, and
 * the caller must [ScanStore.reopen] the scan, which cuts away a row that was left half written.
 */
class ScanWriter internal constructor(
    private val folder: ScanFolder,
    private var info: ScanInfo,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    /** Lets the store know the scan may be shared again. */
    private val onClose: () -> Unit = {},
    openResults: () -> FileOutputStream = folder::openResults,
) : Closeable {
    val id: String get() = info.id

    private val results = openResults()
    private var raw: Pair<BufferedOutputStream, FileOutputStream>? = null
    private var nextFlush = now() + FLUSH_MS
    private var closed = false
    private var failed = false

    init {
        try { folder.writeInfo(info) } catch (e: Throwable) { results.close(); throw e }
    }

    /** [line] is the board's own text, without its CR. */
    fun frame(tMs: Long, line: ByteArray) = guarded {
        val (out) = raw ?: folder.newRaw(info).also { raw = it }
        out.write(tMs.toString().toByteArray(Charsets.US_ASCII))
        out.write(' '.code)
        out.write(line)
        out.write('\n'.code)
        tick()
    }

    fun answer(a: Answer) = guarded {
        results.write(ScanFolder.rowOf(a))
        tick()
    }

    /** Changes the notes. Each call writes the file and fsyncs it, so it is not for every answer. */
    fun info(update: (ScanInfo) -> ScanInfo) {
        info = update(info).copy(id = info.id)
        folder.writeInfo(info)
    }

    private fun tick() {
        if (now() < nextFlush) return
        nextFlush = now() + FLUSH_MS
        flush()
    }

    private fun flush() {
        raw?.let { (out, file) -> out.flush(); file.fd.sync() }
        results.fd.sync()
    }

    private inline fun guarded(block: () -> Unit) {
        if (failed) throw IOException("this scan writer failed earlier; reopen the scan")
        try { block() } catch (e: IOException) { failed = true; throw e }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            if (!failed) flush()
        } finally {
            try { raw?.first?.close() } finally { try { results.close() } finally { onClose() } }
        }
    }

    private companion object {
        const val FLUSH_MS = 5_000L
    }
}
