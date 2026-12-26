package dev.cardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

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
