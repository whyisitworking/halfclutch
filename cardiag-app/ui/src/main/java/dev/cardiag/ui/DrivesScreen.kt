package dev.cardiag.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.cardiag.recording.PastDrive
import kotlin.math.roundToInt

/**
 * The drive or scan being packed for sharing, the last one that could not be ([noRoom] when the phone was full), and a
 * scan that could not be because it was in use.
 */
data class Sharing(val packing: String? = null, val failed: String? = null, val inUse: String? = null, val noRoom: Boolean = false)

/** History (D66): every past drive, newest first, with how it went and its line; a press opens its page. */
@Composable
internal fun DrivesScreen(drives: List<PastDrive>, actions: ScreenActions) {
    val today = today()
    Page("History", if (drives.isEmpty()) "Your drives will draw themselves here." else "Your drives.", "Back to the car", actions) { sizes, colors ->
        if (drives.isEmpty()) item { Plain("Connect the adapter, press Record and go for a drive.", sizes, colors.soft) }
        itemsIndexed(drives, key = { _, it -> it.info.id }, contentType = { _, _ -> "drive" }) { i, drive ->
            val title = remember(drive.info, today) { driveTitle(drive.info, today) }
            val went = remember(drive) { headline(drive) }
            Item(
                title, went, sizes, colors, Modifier.pressable(clickLabel = "see how it went") { actions.open(drive.info) },
                first = i == 0, right = lengthText(drive.info.lengthMs),
            ) { Spacer(Modifier.padding(top = 8.dp).fillMaxWidth().height(46.dp).driveShape(drive, colors)) }
        }
    }
}

/** A whole drive's engine speed as one thin line in ink, with a flag at each moment the user marked. */
private fun Modifier.driveShape(drive: PastDrive, colors: PaperColors) = drawWithCache {
    val rpm = drive.shape?.rpm
    val high = size.height
    fun y(v: Float) = high - 4.dp.toPx() - (v / FULL_RPM).coerceAtMost(1f) * (high - 14.dp.toPx())
    val line = Path()
    rpm?.forEachIndexed { i, v -> val x = size.width * i / rpm.lastIndex; if (i == 0) line.moveTo(x, y(v)) else line.lineTo(x, y(v)) }
    val poles = drive.marks.map { t ->
        val k = (t.toFloat() / drive.info.lengthMs.coerceAtLeast(1)).coerceIn(0f, 1f)
        Offset(size.width * k, y(rpm?.let { it[(k * it.lastIndex).roundToInt()] } ?: 0f))
    }
    val pennants = Path().apply { for (p in poles) pennant(p.x, 1.dp.toPx(), 11.dp.toPx(), 8.dp.toPx()) }
    onDrawBehind {
        drawPath(line, colors.ink, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
        for (p in poles) drawLine(colors.ink, p, Offset(p.x, 1.dp.toPx()), 2.dp.toPx())
        drawPath(pennants, colors.ink)
    }
}

/** A flag's cloth, pointing right from its pole at [x]. */
internal fun Path.pennant(x: Float, top: Float, wide: Float, high: Float) { moveTo(x, top); lineTo(x + wide, top + high / 2); lineTo(x, top + high); close() }

private const val FULL_RPM = 3_600f
