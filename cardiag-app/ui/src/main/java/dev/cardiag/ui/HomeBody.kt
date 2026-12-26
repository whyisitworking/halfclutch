package dev.cardiag.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.cardiag.recording.Link

// What stands under the sentence when there is no engine to show: away from the car, or in one the app cannot read.

/** Away from the car (D64): always where the adapter goes, whatever was driven before. */
@Composable
internal fun HomeBody(link: Link, sizes: LiveSizes, colors: PaperColors, modifier: Modifier = Modifier) = Body(sizes, SOCKET_BLANK * sizes.wide, modifier) {
    SocketDrawing(colors, Modifier.fillMaxWidth())
    // one that is there is not to be plugged in: the sentence says how it stands
    if (link == Link.NONE) Words("Plug it in, then switch on the ignition.", Type.live.sized(sizes.body.dp), Modifier.padding(top = 14.dp, bottom = 6.dp)) { colors.ink }
    Words("The other end of the cable goes into your phone. Halfclutch only reads. It can’t change anything in your car.", Type.liveBody.sized((sizes.body * SMALL).dp)) { colors.soft }
}

/** In a car the app cannot read (D40, D64): what works all the same, in place of an engine that would stand still. */
@Composable
internal fun NewCarBody(sizes: LiveSizes, colors: PaperColors, modifier: Modifier = Modifier) = Body(sizes, above(sizes.body, 1.2f), modifier) {
    Item("Record", "Keeps everything the car says, for later", sizes, colors, first = true)
    Item("Scan", "Checks for engine problems", sizes, colors)
    Item("Coach", "Not yet: it needs to know this car", sizes, colors, dimmed = true)
}

/** Its first thing, which has [blank] dp of its own above what is seen of it, begins where the engine would (D74). */
@Composable
private fun Body(sizes: LiveSizes, blank: Float, modifier: Modifier, content: @Composable () -> Unit) = Column(
    // what scrolls disappears just under the words
    modifier.padding(top = (sizes.wordsAt + sizes.words + 2 * ROOM).dp).verticalScroll(rememberScrollState())
        .padding(start = LiveSizes.MARGIN.dp, end = LiveSizes.MARGIN.dp, top = (LiveSizes.NEXT - ROOM - blank).coerceAtLeast(0f).dp, bottom = 14.dp),
) { content() }
