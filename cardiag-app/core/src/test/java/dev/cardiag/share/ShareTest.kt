package dev.cardiag.share

import dev.cardiag.drive.DriveInfo
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.time.ZoneId
import java.util.zip.ZipInputStream

class ShareTest {
    @get:Rule val folder = TemporaryFolder()
    private val vin = "ABCDEFGH123456789"
    private fun hex(s: String) = s.toByteArray().joinToString("") { "%02X".format(it) }
    // a 09 02 reply of 20 bytes, the VIN split over a first frame and two consecutive frames
    private val log = "0 t2C080100000000000000\n" +
        "1 t7E88" + "1014" + "490201" + hex(vin.substring(0, 3)) + "\n" +
        "2 t7E88" + "21" + hex(vin.substring(3, 10)) + "\n" +
        "3 t7E88" + "22" + hex(vin.substring(10, 17)) + "\n"
    private val source = { out: OutputStream -> out.write(log.toByteArray()) }
    private val blanked = listOf(
        "0 t2C080100000000000000",
        "1 t7E88" + "1014" + "490201" + "585858",
        "2 t7E88" + "21" + "58".repeat(7),
        "3 t7E88" + "22" + "58".repeat(7),
    )

    private fun unzip(write: (OutputStream) -> Unit): List<Pair<String, String>> {
        val out = ByteArrayOutputStream().also(write)
        return ZipInputStream(out.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name to String(z.readBytes()) }.toList() }
    }

    private fun file(name: String, text: String) = File(folder.root, name).apply { writeText(text) }

    @Test fun aDriveZipHasTheLogBlankedThenTheFilesThenTheExtras() {
        val notes = file("drive.json", "{\"id\":\"1\"}")
        val entries = unzip { writeDriveZip(it, "# start_epoch_ms=1 port=usb\n".toByteArray(), source, emptyList(), listOf(notes, File(folder.root, "coach.json")), mapOf("signals.json" to "{}")) }
        assertEquals(listOf("raw.log", "drive.json", "signals.json"), entries.map { it.first })
        val raw = entries[0].second.lines()
        assertEquals(listOf("# start_epoch_ms=1 port=usb", "# what the car broadcasts by itself, and what was asked of it and answered", "# the car's identity number is blanked"), raw.take(3))
        assertEquals(blanked, raw.drop(3).filter { it.isNotEmpty() })
        assertEquals("{\"id\":\"1\"}", entries[1].second)
    }

    /** Without a VIN the log goes as it is, and its header says nothing was blanked. */
    @Test fun aDriveZipWithoutAVinSaysNothingOfBlanking() {
        val plain = "0 t2C080100000000000000\n"
        val raw = unzip { writeDriveZip(it, "# h\n".toByteArray(), { s -> s.write(plain.toByteArray()) }, emptyList(), emptyList(), emptyMap()) }.single().second
        assertEquals("# h\n# what the car broadcasts by itself, and what was asked of it and answered\n$plain", raw)
    }

    /** A VIN known from a scan, the same one twice, is blanked once over. */
    @Test fun aKnownVinIsBlankedInADriveZip() {
        val piece = "0 t7E88" + "21" + hex(vin.substring(3, 10)) + "\n"
        val raw = unzip { writeDriveZip(it, "# h\n".toByteArray(), { s -> s.write(piece.toByteArray()) }, listOf(vin.toByteArray(), vin.toByteArray()), emptyList(), emptyMap()) }.single().second
        assertTrue(raw, raw.endsWith("0 t7E88" + "21" + "58".repeat(7) + "\n"))
    }

    @Test fun aScanZipHasItsNotesAsTheyAreTheResultsBlankedThenTheLog() {
        val notes = file("scan.json", "{\"id\":\"1\",\"note\":\"$vin\"}")
        val results = file("results.csv", "t_ms,module,request,outcome,code,declared,bytes,from\n5,7E0,0902,ANSWERED,,20,490201${hex(vin)},7E8\n")
        val entries = unzip { writeScanZip(it, notes, listOf(results, File(folder.root, "results-set-aside.csv")), source, listOf(vin.toByteArray())) }
        assertEquals(listOf("scan.json", "results.csv", "raw.log"), entries.map { it.first })
        assertEquals(notes.readText(), entries[0].second)
        assertTrue(entries[1].second, entries[1].second.contains("490201" + "58".repeat(17)))
        assertFalse(entries[1].second.contains(hex(vin).substring(0, 12)))
        assertEquals(blanked, entries[2].second.lines().filter { it.isNotEmpty() })
    }

    /** A VIN only in the raw log is found there, and blanked in the results too. */
    @Test fun aScanZipBlanksAVinFoundOnlyInItsLog() {
        val results = file("results.csv", "t_ms,module,request,outcome,code,declared,bytes,from\n")
        val entries = unzip { writeScanZip(it, file("scan.json", "{}"), listOf(results), source, emptyList()) }
        assertEquals(blanked, entries.last().second.lines().filter { it.isNotEmpty() })
    }

    @Test fun aScanZipWithoutAVinIsByteForByte() {
        val text = "t_ms,module,request,outcome,code,declared,bytes,from\n5,7E0,010C,ANSWERED,,4,410C1AF8,7E8\n"
        val plain = "0 t2C080100000000000000\n"
        val entries = unzip { writeScanZip(it, file("scan.json", "{}"), listOf(file("results.csv", text)), { s -> s.write(plain.toByteArray()) }, emptyList()) }
        assertEquals(listOf("scan.json" to "{}", "results.csv" to text, "raw.log" to plain), entries)
    }

    /** Named by when it began, by the phone's clock and zone, the same in any language. */
    @Test fun aSharesNameIsWhatAndWhen() {
        val zone = ZoneId.of("Asia/Kolkata")
        assertEquals("Halfclutch 2026-12-22 14.03.07.zip", ShareName.of(DriveInfo("1", 1_797_928_387_000), zone))
        assertEquals("Halfclutch scan 2026-12-22 14.03.07.zip", ShareName.of(ScanInfo(id = "1", car = "c", startedAtMs = 1_797_928_387_000, engine = ScanEngine.OFF), zone))
        assertEquals("Halfclutch 1970-01-01 00.00.00.zip", ShareName.of(DriveInfo("1", 0), ZoneId.of("UTC")))
    }
}
