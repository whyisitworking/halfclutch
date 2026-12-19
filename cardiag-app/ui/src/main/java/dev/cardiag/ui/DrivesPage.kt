package dev.cardiag.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.DriveShape
import dev.cardiag.recording.PastDrive
import dev.cardiag.ui.engine.EngineMotion
import java.time.LocalDate

/** Every past drive, newest first, each with its own line and a way to send it somewhere. */
@Composable
internal fun DrivesPage(drives: List<PastDrive>, sharing: Sharing, inks: Inks, onShare: (DriveInfo) -> Unit) {
    val today = remember(drives) { LocalDate.now() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp)) {
        item(contentType = "line") { Line(inks.range.awake.ink) }
        if (drives.isEmpty()) item {
            Words("Your drives will draw themselves here.", Type.row, Modifier.padding(top = 14.dp)) { inks.ink }
            Words("Connect the adapter, press Record and go for a drive.", Type.body) { inks.soft }
        }
        items(drives, key = { it.info.id }, contentType = { "drive" }) { DriveRow(it, today, sharing, inks, onShare) }
    }
}

@Composable
private fun DriveRow(drive: PastDrive, today: LocalDate, sharing: Sharing, inks: Inks, onShare: (DriveInfo) -> Unit) {
    val info = drive.info
    val title = remember(info, today) { driveTitle(info, today) }
    val free = sharing.packing == null
    Column(Modifier.padding(top = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Words(title, Type.row, Modifier.weight(1f)) { inks.ink }
            Words(
                when (info.id) { sharing.packing -> "Packing…"; sharing.failed -> "No room to pack it"; else -> lengthText(info.lengthMs) },
                Type.row,
            ) { inks.ink }
            Box(Modifier.offset(x = 12.dp).size(48.dp).pressable(free) { onShare(info) }, contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_share), "Share the drive of $title", colorFilter = ColorFilter.tint(if (free) inks.ink else inks.soft))
            }
        }
        Spacer(Modifier.fillMaxWidth().padding(bottom = 10.dp).aspectRatio(346f / 52f).driveLine(drive.shape, inks))
        Line(inks.range.awake.rule)
    }
}

/** The whole drive as one line, red where the engine worked hard. Worked out once for each size. */
private fun Modifier.driveLine(shape: DriveShape?, inks: Inks) = drawWithCache {
    val unit = size.width / 346f
    val points = shape?.rpm?.mapIndexed { i, rpm -> Offset(i * 1.505f * unit, (50 - (rpm / 78).coerceAtMost(49f)) * unit) }.orEmpty()
    val colors = shape?.effort?.map { mix(inks.ink, inks.red, EngineMotion.smooth((it * 100 - 10) / 45)) }.orEmpty()
    onDrawBehind { for (i in 1 until points.size) drawLine(colors[i], points[i - 1], points[i], 1.6f * unit) }
}

@Composable
private fun Line(color: Color) = Spacer(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(color) })
