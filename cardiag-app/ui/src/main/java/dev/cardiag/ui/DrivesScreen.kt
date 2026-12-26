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
import dev.cardiag.coach.Verdict
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.PastDrive
import dev.cardiag.ui.engine.evened
import dev.cardiag.ui.engine.risen
import kotlin.math.roundToInt

/**
 * The drive or scan being packed for sharing, or for the Downloads folder ([saving]); the last one [saved] there; the last one that could not be ([noRoom] when the phone was full), and a
 * scan that could not be because it was in use.
 */
data class Sharing(val packing: String? = null, val failed: String? = null, val inUse: String? = null, val noRoom: Boolean = false, val saving: Boolean = false, val saved: String? = null)

/** History (D66): every past drive, newest first, with how it went and its line; a press opens its page. */
@Composable
internal fun DrivesScreen(drives: List<PastDrive>, auto: Boolean, actions: ScreenActions) {
    val today = today()
    Page("History", Back(HOME), actions, if (drives.isEmpty()) "Your drives will draw themselves here." else null, blank = { above(it.body, if (drives.isEmpty()) 1.4f else 1.2f) }) { sizes, colors ->
        if (drives.isEmpty()) item { Plain(if (auto) "Plug in the adapter and drive. It records itself." else "Plug in the adapter, press Record and go for a drive.", sizes, colors.soft) }
        itemsIndexed(drives, key = { _, it -> it.info.id }, contentType = { _, _ -> "drive" }) { i, drive ->
            val title = remember(drive.info, today) { driveTitle(drive.info, today) }
            val went = remember(drive) { headline(drive) }
            Item(
                title, went, sizes, colors, Modifier.pressable(clickLabel = "see how it went") { actions.open(drive.info) },
                first = i == 0, right = lengthText(drive.info.lengthMs), key = nameKey(drive.info),
            ) { DriveShape(drive, colors, Modifier.padding(top = 8.dp)) }
        }
    }
}

/** By what the name of [drive] and its line are found on every screen that shows them (Carried.kt). */
internal fun nameKey(drive: DriveInfo) = "drive ${drive.id}"
internal fun lineKey(drive: DriveInfo) = "line ${drive.id}"

/** A whole drive's engine speed as one thin line in ink, with a flag at each moment the user marked, and what went well over it and what did not under it (D76). */
@Composable
internal fun DriveShape(drive: PastDrive, colors: PaperColors, modifier: Modifier = Modifier) {
    val line = rememberThing(lineKey(drive.info), drive.shape?.let { DriveLine(it.rpm, edge = 0f, foot = SHAPE_FOOT, less = SHAPE_LESS, thick = 1.5f, colors.ink, colors.ink) }, far = FAR)
    Spacer(modifier.fillMaxWidth().height(LINE_HIGH).placeOf(line).driveShape(drive, colors) { line?.away == true })
}

/** What is empty above a drive's line, in dp: the flags reach the top, the line as high as it rises, with the good dots over it. */
internal fun lineBlank(drive: PastDrive): Float {
    if (drive.marks.isNotEmpty()) return 1f
    val rpm = drive.shape?.rpm?.let(::evened) ?: return 0f
    fun y(v: Float) = LINE_HIGH.value - SHAPE_FOOT - risen(v) * (LINE_HIGH.value - SHAPE_LESS)
    val dots = drive.dots.filter { it.verdict >= Verdict.GOOD }.minOfOrNull { y(rpm[placeOf(it.tMs, drive.info.lengthMs, rpm)]) - SHAPE_APART - SHAPE_DOT }
    return minOf(y(rpm.max()), dots ?: Float.MAX_VALUE).coerceAtLeast(0f)
}

/** Which point of the line [rpm] a moment of a drive [lengthMs] long is at. */
internal fun placeOf(tMs: Long, lengthMs: Long, rpm: FloatArray) = ((tMs.toFloat() / lengthMs.coerceAtLeast(1)).coerceIn(0f, 1f) * rpm.lastIndex).roundToInt()

private fun Modifier.driveShape(drive: PastDrive, colors: PaperColors, lineAway: () -> Boolean) = drawWithCache {
    val rpm = drive.shape?.rpm?.let(::evened)
    val high = size.height
    fun y(v: Float) = high - SHAPE_FOOT.dp.toPx() - risen(v) * (high - SHAPE_LESS.dp.toPx())
    val line = Path()
    rpm?.forEachIndexed { i, v -> val x = size.width * i / rpm.lastIndex; if (i == 0) line.moveTo(x, y(v)) else line.lineTo(x, y(v)) }
    val poles = drive.marks.map { t ->
        val k = (t.toFloat() / drive.info.lengthMs.coerceAtLeast(1)).coerceIn(0f, 1f)
        Offset(size.width * k, y(rpm?.let { it[(k * it.lastIndex).roundToInt()] } ?: 0f))
    }
    // the fine ones are left out: there are so many that they would hide the line
    val radius = (if (drive.dots.size > 120) SHAPE_DOT * .75f else SHAPE_DOT).dp.toPx()
    val dots = if (rpm == null) emptyList() else drive.dots.filter { it.verdict != Verdict.FINE }.map {
        val at = placeOf(it.tMs, drive.info.lengthMs, rpm)
        colors.of(it.verdict) to Offset(size.width * at / rpm.lastIndex, y(rpm[at]) + SHAPE_APART.dp.toPx() * if (it.verdict == Verdict.BAD) 1 else -1)
    }
    val pennants = Path().apply { for (p in poles) pennant(p.x, 1.dp.toPx(), 11.dp.toPx(), 8.dp.toPx()) }
    onDrawBehind {
        if (!lineAway()) drawPath(line, colors.ink, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
        for ((color, at) in dots) drawCircle(color, radius, at)
        for (p in poles) drawLine(colors.ink, p, Offset(p.x, 1.dp.toPx()), 2.dp.toPx())
        drawPath(pennants, colors.ink)
    }
}

/** A flag's cloth, pointing right from its pole at [x]. */
internal fun Path.pennant(x: Float, top: Float, wide: Float, high: Float) { moveTo(x, top); lineTo(x + wide, top + high / 2); lineTo(x, top + high); close() }

/** How high a drive's line is on a page. */
internal val LINE_HIGH = 46.dp
/** The line's foot over that, and how much lower than it the line is, in dp; its dots stand this far from it. */
private const val SHAPE_FOOT = 12f
private const val SHAPE_LESS = 22f
private const val SHAPE_APART = 8.5f
private const val SHAPE_DOT = 3.4f
