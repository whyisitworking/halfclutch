package dev.cardiag.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.cardiag.recording.Link

// What stands under the sentence when there is no engine to show: away from the car, or in one the app cannot read.

/** Away from the car (D64): always where the adapter goes, whatever was driven before. */
@Composable
internal fun HomeBody(link: Link, sizes: LiveSizes, colors: PaperColors, modifier: Modifier = Modifier) = Body(sizes, modifier) {
    SocketDrawing(colors, Modifier.fillMaxWidth())
    // one that is there is not to be plugged in: the sentence says how it stands
    if (link == Link.NONE) Words("Plug it in, then switch on the ignition.", Type.live.sized(sizes.body.dp), Modifier.padding(top = 14.dp, bottom = 6.dp)) { colors.ink }
    Words("The other end of the cable goes into your phone. Cardiag only reads. It can’t change anything in your car.", Type.liveBody.sized((sizes.body * SMALL).dp)) { colors.soft }
}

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

/** A line of the body between two rules: a [title] and what is known of it under it. One that does not work yet has its title [dimmed]. */
@Composable
private fun Item(title: String, line: String, sizes: LiveSizes, colors: PaperColors, dimmed: Boolean = false, first: Boolean = false) = Column(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.drawBehind {
        val rule = 1.dp.toPx()
        if (first) drawRect(colors.ink, size = size.copy(height = rule))
        drawRect(colors.rule, Offset(0f, size.height - rule), size.copy(height = rule))
    }.padding(vertical = 13.dp),
) {
    Words(title, Type.live.sized((sizes.body * 1.06f).dp), Modifier.alpha(if (dimmed) OFF else 1f)) { colors.ink }
    Words(line, Type.liveBody.sized((sizes.body * SMALL).dp)) { colors.soft }
}

/** The grey lines, beside the others. */
private const val SMALL = .94f
