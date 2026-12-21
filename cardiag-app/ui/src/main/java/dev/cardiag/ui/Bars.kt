package dev.cardiag.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

// What every screen stands on: its paper, its margins and the bar at its top.

/** Where everything on the screen starts and ends. */
internal val MARGIN = 22.dp

/** The bar at the top of every screen: always as high, so that what is below it stands in the same place. */
internal fun Modifier.topBar() = heightIn(min = 60.dp).padding(start = MARGIN, end = MARGIN, top = 14.dp, bottom = 8.dp)

/** A whole screen on its paper, inside the parts of the phone that may be drawn on. */
@Composable
internal fun Screen(inks: Inks, content: @Composable ColumnScope.() -> Unit) = Box {
    // in a layer of its own, so that a warmer background does not draw the words again
    Spacer(Modifier.fillMaxSize().drawBehind { drawRect(inks.paper) })
    Column(Modifier.fillMaxSize().safeDrawingPadding(), content = content)
}

/** A top bar that leads one step back: the arrow, a [title], and on the right whatever [end] adds. */
@Composable
internal fun BackBar(title: String, backLabel: String, inks: Inks, onBack: () -> Unit, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().topBar(), verticalAlignment = Alignment.CenterVertically) {
        BarIcon(R.drawable.ic_back, backLabel, inks.range.awake.ink, atEnd = false, onBack)
        Words(title, Type.row, Modifier.weight(1f), maxLines = 1) { inks.ink }
        end()
    }
}

/**
 * An icon in a top bar, at its start or [atEnd]. It is drawn on the margin, so it lines up with
 * everything below it, and can be pressed well around it. Its colour is fixed while it is shown.
 */
@Composable
internal fun BarIcon(@DrawableRes icon: Int, label: String, tint: Color, atEnd: Boolean, onClick: () -> Unit) =
    Box(Modifier.width(36.dp).height(38.dp).requiredSize(48.dp).offset(x = if (atEnd) 9.dp else (-9).dp).pressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Image(painterResource(icon), label, colorFilter = ColorFilter.tint(tint))
    }

/** A rule across the width, 1 dp high. */
@Composable
internal fun Line(color: Color) = Spacer(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(color) })

/** A list, a dot before each line, 6 dp below what stands above it. */
@Composable
internal fun Bullets(lines: List<String>, color: ColorProducer) = Column(Modifier.padding(top = 6.dp)) {
    for (line in lines) Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.padding(top = 8.dp).size(6.dp).drawBehind { drawCircle(color()) })
        Words(line, Type.body) { color() }
    }
}

/** A button's face, with 4 dp corners: solid when [filled], otherwise outlined 2 dp. [color] is read while drawing. */
internal fun Modifier.buttonFace(filled: Boolean, color: () -> Color) = drawBehind {
    val corner = CornerRadius(4.dp.toPx())
    val line = 2.dp.toPx()
    if (filled) drawRoundRect(color(), cornerRadius = corner)
    else drawRoundRect(color(), Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, Stroke(line))
}
