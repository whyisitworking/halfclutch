package dev.cardiag.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import dev.cardiag.recording.PastDrive

/**
 * What a past drive was like (D66): the moments the user marked, then what the coach says of it, gathered by kind. Every
 * time plays the drive from just before that moment. It says the same whether the coach was on or off on the drive.
 */
@Composable
internal fun DriveScreen(drive: PastDrive, fromCar: Boolean, sharing: Sharing, actions: ScreenActions) {
    val today = today()
    val caption = remember(drive.info, today) { "${driveTitle(drive.info, today)} · ${lengthText(drive.info.lengthMs)}" }
    val sentence = remember(drive) { headline(drive) }
    val bad = remember(drive) { groups(drive.said.orEmpty(), good = false) }
    val good = remember(drive) { groups(drive.said.orEmpty(), good = true) }
    Page(
        caption, sentence, if (fromCar) "Back to the car" else "Back to History", actions,
        bar = listOf(
            BarButton(shareWord(drive.info.id, sharing), aside = true, enabled = sharing.packing == null) { actions.share(drive.info) },
            BarButton("Play the drive") { actions.play() },
        ),
    ) { sizes, colors ->
        if (drive.marks.isNotEmpty()) item("marks") {
            Column {
                Heading("Moments you marked", sizes, colors, first = true)
                Times(drive.marks, sizes, colors, actions)
            }
        }
        part("To work on", bad, first = drive.marks.isEmpty(), sizes, colors, actions)
        part("Went well", good, first = drive.marks.isEmpty() && bad.isEmpty(), sizes, colors, actions)
    }
}

private fun LazyListScope.part(name: String, groups: List<Group>, first: Boolean, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions) {
    if (groups.isEmpty()) return
    item(name) { Heading(name, sizes, colors, first) }
    items(groups, key = { it.reason.name }) { GroupItem(it, sizes, colors, actions) }
}

@Composable
private fun GroupItem(group: Group, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions) =
    Unfolds(group.reason.title, group.reason.tip, group.count, sizes, colors) {
        Times(group.remarks.map { it.momentMs }, sizes, colors, actions, Modifier.padding(bottom = 16.dp)) {
            if (!group.reason.good) Box(Modifier.heightIn(min = 48.dp).pressable { actions.openLesson(group.reason.lesson) }, contentAlignment = Alignment.Center) {
                Words("Practise this", Type.live.copy(textDecoration = TextDecoration.Underline).sized(sizes.body.dp)) { colors.ink }
            }
        }
    }

/** A line of a list that opens in place on a press, to show what is [inside]. */
@Composable
internal fun Unfolds(title: String, line: String?, right: String?, sizes: LiveSizes, colors: PaperColors, inside: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) -90f else 90f, settle(), label = "chevron")
    Column(Modifier.fillMaxWidth().ruled(colors)) {
        Row(
            Modifier.fillMaxWidth().pressable(clickLabel = if (open) "close" else "open") { open = !open }.semantics(mergeDescendants = true) { stateDescription = if (open) "Open" else "Closed" }.padding(vertical = 13.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Words(title, Type.live.sized((sizes.body * 1.06f).dp)) { colors.ink }
                line?.let { Words(it, Type.liveBody.sized((sizes.body * SMALL).dp)) { colors.soft } }
            }
            right?.let { Words(it, Type.live.sized(sizes.body.dp), maxLines = 1) { colors.ink } }
            Image(painterResource(R.drawable.ic_chevron), null, Modifier.graphicsLayer { rotationZ = turn }, colorFilter = ColorFilter.tint(colors.ink))
        }
        AnimatedVisibility(open) { inside() }
    }
}

/** A button for each of [atMs], which plays the drive from just before it, and whatever else [end] adds. */
@Composable
private fun Times(atMs: List<Long>, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) =
    FlowRow(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        for (t in atMs) Box(
            Modifier.heightIn(min = 48.dp).widthIn(min = 72.dp).pressable { actions.play(t) }.semantics { contentDescription = "Play from ${clock(t)}" }.drawBehind {
                val line = 1.dp.toPx()
                drawRoundRect(colors.ink, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(4.dp.toPx()), Stroke(line))
            }.padding(horizontal = 13.dp),
            contentAlignment = Alignment.Center,
        ) { Words(clock(t), Type.live.sized(sizes.body.dp), maxLines = 1) { colors.ink } }
        end()
    }
