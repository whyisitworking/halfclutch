package dev.cardiag.share

import dev.cardiag.files.BUFFER
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val DRIVE_LOG = "# what the car broadcasts by itself, and what was asked of it and answered\n"
private const val BLANKED = "# the car's identity number is blanked\n"

/**
 * One zip of a drive: raw.log, then each of [files] that exists as it is, then [extra] files by name. raw.log is
 * [header], a line saying what it holds, one saying the VIN is blanked when it is, then [source]'s lines with every VIN
 * in [vins], and any found in its own replies (up to 16 different ones), blanked (D46). [source] writes the lines as
 * "<t> <row>\n" and is read again for each pass; it is read before anything is written, so that no line goes out
 * unmasked.
 */
internal fun writeDriveZip(
    to: OutputStream, header: ByteArray, source: (OutputStream) -> Unit, vins: List<ByteArray>, files: List<File>, extra: Map<String, String>,
) {
    val log = VinMask.prepareRawLog(source, vins.distinctBy { it.toList() })
    ZipOutputStream(to).use { zip ->
        // every entry is written through one buffer, flushed before the next entry starts
        val out = BufferedOutputStream(zip, BUFFER)
        fun entry(name: String, write: (OutputStream) -> Unit) {
            out.flush()
            zip.putNextEntry(ZipEntry(name))
            write(out)
            out.flush()
        }
        entry("raw.log") {
            it.write(header)
            it.write(DRIVE_LOG.toByteArray())
            if (log.vins.isNotEmpty()) it.write(BLANKED.toByteArray())
            log.writeTo(it)
        }
        for (file in files) if (file.exists()) {
            entry(file.name) { out -> file.inputStream().use { it.copyTo(out) } }
        }
        for ((name, text) in extra) entry(name) { it.write(text.toByteArray()) }
    }
}

/**
 * One zip of a scan: [notes] as they are (they never hold the VIN), each of [csvs] that exists, then raw.log from
 * [source]. Every VIN in [vins], and any the raw log's replies hold, is blanked in all but [notes]. Everything
 * streams, row by row and line by line; without a VIN the files go in unchanged. [source] is read before anything is
 * written, so that no file goes out unmasked.
 */
internal fun writeScanZip(to: OutputStream, notes: File, csvs: List<File>, source: (OutputStream) -> Unit, vins: List<ByteArray>) {
    val raw = VinMask.prepareRawLog(source, vins)
    val found = raw.vins
    ZipOutputStream(to).use { zip ->
        // every entry is written through one buffer, flushed before the next entry starts
        val out = BufferedOutputStream(zip, BUFFER)
        for (file in listOf(notes) + csvs) if (file.exists()) {
            zip.putNextEntry(ZipEntry(file.name))
            if (found.isEmpty() || file == notes) file.inputStream().use { it.copyTo(out) }
            else file.inputStream().use { VinMask.maskCsv(it, out, found) }
            out.flush()
        }
        zip.putNextEntry(ZipEntry("raw.log"))
        raw.writeTo(out)
        out.flush()
    }
}
