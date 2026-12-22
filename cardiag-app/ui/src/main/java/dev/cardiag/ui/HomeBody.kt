package dev.cardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.cardiag.check.EngineCheck
import dev.cardiag.recording.DriveShape
import dev.cardiag.recording.Link
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

// What stands under the sentence when there is no engine to show: away from the car, or in one the app cannot read.

/** Away from the car (D64): the socket before the first drive; then the last drive and the last engine check, each with its date. Nothing until it is known which. */
@Composable
internal fun HomeBody(home: Home?, check: EngineCheck?, link: Link, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions, modifier: Modifier = Modifier) = Body(sizes, modifier) {
    // one that is there is not to be plugged in: the sentence says how it stands
    val absent = link == Link.NONE
    when {
        home == null -> Unit
        home.last == null -> {
            SocketDrawing(colors, Modifier.fillMaxWidth())
            if (absent) Words("Plug it in, then switch on the ignition.", Type.live.sized(sizes.body.dp), Modifier.padding(top = 14.dp, bottom = 6.dp)) { colors.ink }
            Words("The other end of the cable goes into your phone. Cardiag only reads. It can’t change anything in your car.", Type.liveBody.sized((sizes.body * SMALL).dp)) { colors.soft }
        }
        else -> {
            val drive = home.last.past
            val today = today()
            Item(
                remember(drive.info, today) { driveTitle(drive.info, today) }, coachLine(drive.coach), sizes, colors, first = true, end = lengthText(drive.info.lengthMs),
                opens = "open this drive", onClick = { actions.open(drive.info) },
            ) { Spacer(Modifier.padding(top = 8.dp).fillMaxWidth().height(46.dp).shape(drive.shape, home.last.marks, colors)) }
            check?.let {
                val made = remember(it, today) { "${if (partly(it)) "Partly checked" else "Checked"} ${checkDay(it, today).replaceFirstChar(Char::lowercase)}" }
                Item(checkResult(it), made, sizes, colors, opens = "open the scans", onClick = actions::openScan)
            }
            if (absent) Words("Plug in the adapter to see your engine.", Type.liveBody.sized((sizes.body * SMALL).dp), Modifier.padding(top = 16.dp)) { colors.soft }
        }
    }
}

private fun checkDay(check: EngineCheck, today: LocalDate) = Formats.dated(Instant.ofEpochMilli(check.atMs).atZone(ZoneId.systemDefault()), today, Locale.getDefault())

/** In a car the app cannot read (D40, D64): what works all the same, in place of an engine that would stand still. */
@Composable
internal fun NewCarBody(sizes: LiveSizes, colors: PaperColors, modifier: Modifier = Modifier) = Body(sizes, modifier) {
    Item("Record", "Keeps everything the car says, for later", sizes, colors, first = true)
    Item("Scan", "Checks for engine problems", sizes, colors)
    Item("Coach", "Not yet: it needs to know this car", sizes, colors, dimmed = true)
}

@Composable
private fun Body(sizes: LiveSizes, modifier: Modifier, content: @Composable () -> Unit) = Column(
    modifier.padding(top = sizes.bodyTop.dp, bottom = sizes.bodyFoot.dp).verticalScroll(rememberScrollState()).padding(horizontal = sizes.margin.dp),
) { content() }

/** A line of the body between two rules: a [title], what is known of it under it, and perhaps something at its [end] and [below]. A press [opens] it; one that does not work yet has its title [dimmed]. */
@Composable
private fun Item(
    title: String, line: String?, sizes: LiveSizes, colors: PaperColors, dimmed: Boolean = false, first: Boolean = false, end: String? = null,
    opens: String? = null, onClick: (() -> Unit)? = null, below: @Composable () -> Unit = {},
) = Column(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.pressable(clickLabel = opens, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {}).drawBehind {
        val rule = 1.dp.toPx()
        if (first) drawRect(colors.ink, size = size.copy(height = rule))
        drawRect(colors.rule, Offset(0f, size.height - rule), size.copy(height = rule))
    }.padding(vertical = 13.dp),
) {
    val large = Type.live.sized((sizes.body * 1.06f).dp)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Words(title, large, Modifier.weight(1f).alpha(if (dimmed) OFF else 1f)) { colors.ink }
        end?.let { Words(it, Type.live.sized(sizes.body.dp)) { colors.ink } }
    }
    line?.let { Words(it, Type.liveBody.sized((sizes.body * SMALL).dp)) { colors.soft } }
    below()
}

/** A drive's engine speed as one thin line in ink, with a flag at each marked moment; nothing until it is worked out. */
private fun Modifier.shape(shape: DriveShape?, marks: List<Float>, colors: PaperColors) = drawWithCache {
    val d = density
    val rpm = shape?.rpm ?: FloatArray(0)
    fun y(i: Int) = size.height - 4 * d - rpm[i].coerceAtMost(3600f) / 3600 * (size.height - 14 * d)
    val line = Path().apply { for (i in rpm.indices) (i * size.width / rpm.lastIndex).let { x -> if (i == 0) moveTo(x, y(i)) else lineTo(x, y(i)) } }
    val poles = Path()
    val pennants = Path()
    if (rpm.isNotEmpty()) for (mark in marks) {
        val x = mark * size.width
        poles.moveTo(x, y((mark * rpm.lastIndex).toInt())); poles.lineTo(x, d)
        pennants.moveTo(x, d); pennants.lineTo(x + 11 * d, 5 * d); pennants.lineTo(x, 9 * d); pennants.close()
    }
    onDrawBehind {
        drawPath(line, colors.ink, style = Stroke(1.5f * d, join = StrokeJoin.Round))
        drawPath(poles, colors.ink, style = Stroke(2 * d))
        drawPath(pennants, colors.ink)
    }
}

/** The grey lines, beside the others. */
private const val SMALL = .94f
