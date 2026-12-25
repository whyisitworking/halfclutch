package dev.cardiag.share

import dev.cardiag.drive.DriveInfo
import dev.cardiag.scan.ScanInfo
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The name of a share's file: what it is and when it began by the phone's clock, the same in any language. */
object ShareName {
    fun of(drive: DriveInfo, zone: ZoneId = ZoneId.systemDefault()) = name("Halfclutch", drive.startedAtMs, zone)

    fun of(scan: ScanInfo, zone: ZoneId = ZoneId.systemDefault()) = name("Halfclutch scan", scan.startedAtMs, zone)

    private fun name(prefix: String, startedAtMs: Long, zone: ZoneId): String =
        "$prefix ${Instant.ofEpochMilli(startedAtMs).atZone(zone).format(FORMAT)}.zip"

    private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss", Locale.ROOT)
}
