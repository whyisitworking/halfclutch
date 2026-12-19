package dev.cardiag.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.DriveShape
import dev.cardiag.ui.engine.EngineMotion
import java.time.LocalDate

/** [shape] is null until it has been worked out. */
@Immutable
class PastDrive(val info: DriveInfo, val shape: DriveShape?)

/** Every past drive, newest first, each with its own line and a way to send it somewhere. */
@Composable
fun DrivesPage(drives: List<PastDrive>, sharing: String?, onShare: (DriveInfo) -> Unit) {
    val paper = LocalPaper.current
    if (drives.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 8.dp)) {
            Line(strong = true)
            Text("Your drives will draw themselves here.", Modifier.padding(top = 14.dp), color = paper.ink, style = Row17)
            Text("Connect the adapter, press Record and go for a drive.", color = paper.soft, style = Body)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp)) {
        item { Line(strong = true) }
        items(drives, key = { it.info.id }) { drive ->
            Column(Modifier.padding(top = 4.dp)) {
                val title = driveTitle(drive.info, LocalDate.now())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), color = paper.ink, style = Row17)
                    Text(if (sharing == drive.info.id) "Packing…" else lengthText(drive.info.lengthMs), color = paper.ink, style = Row17)
                    IconButton({ onShare(drive.info) }, Modifier.offset(x = 12.dp), enabled = sharing == null) {
                        Icon(painterResource(R.drawable.ic_share), "Share the drive of $title", tint = if (sharing == null) paper.ink else paper.soft)
                    }
                }
                Canvas(Modifier.fillMaxWidth().padding(bottom = 10.dp).aspectRatio(346f / 52f)) {
                    val shape = drive.shape ?: return@Canvas
                    val unit = size.width / 346f
                    fun at(i: Int) = Offset(i * 1.505f * unit, (50 - (shape.rpm[i] / 78).coerceAtMost(49f)) * unit)
                    for (i in 1 until shape.rpm.size) {
                        drawLine(paper.heat(EngineMotion.smooth((shape.effort[i] * 100 - 10) / 45)), at(i - 1), at(i), 1.6f * unit)
                    }
                }
                Line()
            }
        }
    }
}

@Composable
private fun Line(strong: Boolean = false) {
    val paper = LocalPaper.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(if (strong) paper.ink else paper.rule))
}
