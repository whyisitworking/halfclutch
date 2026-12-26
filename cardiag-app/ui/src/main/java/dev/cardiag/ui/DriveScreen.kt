package dev.cardiag.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import dev.cardiag.coach.Dot
import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.Verdict
import dev.cardiag.recording.PastDrive

/**
 * What a past drive was like (D66): the moments the user marked, then what the coach says of it, gathered by kind. Every
 * time plays the drive from just before that moment. It says the same whatever the coach's mode was on the drive.
 */
@Composable
internal fun DriveScreen(drive: PastDrive, fromCar: Boolean, lessons: LessonBook, sharing: Sharing, actions: ScreenActions) {
    val today = today()
    val title = remember(drive.info, today) { driveTitle(drive.info, today) }
    val went = remember(drive) { headline(drive, short = true) }
    val id = drive.info.id
    val saved = sharing.saved == id
    val under = when {
        saved -> "It’s in your phone’s Downloads folder."
        sharing.failed == id || sharing.inUse == id -> "${shareWord(id, sharing)}."
        else -> went
    }
    val bad = remember(drive) { groups(drive.said.orEmpty(), good = false) }
    val good = remember(drive) { groups(drive.said.orEmpty(), good = true) }
    Page(
        title, Back(if (fromCar) HOME else "History"), actions, under, news = under !== went,
        bar = listOf(
            BarButton("Share", R.drawable.ic_share, enabled = sharing.packing == null, busy = sharing.packing == id && !sharing.saving) { actions.share(drive.info) },
            BarButton(if (saved) "Saved to Downloads" else "Download", if (saved) R.drawable.ic_check else R.drawable.ic_download, enabled = sharing.packing == null, busy = sharing.packing == id && sharing.saving) { actions.download(drive.info) },
            BarButton("Play the drive") { actions.play() },
        ),
        end = { sizes, colors -> Words(lengthText(drive.info.lengthMs), Type.live.sized(sizes.button.dp), maxLines = 1) { colors.soft } },
        key = nameKey(drive.info), blank = { remember(drive) { lineBlank(drive) } },
    ) { sizes, colors ->
        item("line") {
            Column(Modifier.padding(bottom = BETWEEN)) {
                DriveShape(drive, colors)
                if (drive.dots.isNotEmpty()) Tally(drive.dots, sizes, colors)
            }
        }
        if (drive.marks.isNotEmpty()) item("marks") {
            Column {
                Heading("Moments you marked", sizes, colors)
                Times(drive.marks, sizes, colors, actions)
            }
        }
        part("To work on", bad, lessons, sizes, colors, actions)
        part("Went well", good, lessons, sizes, colors, actions)
    }
}

/** How many of each: "22 good, 106 fine, 22 bad", and the exceptional if there were any. */
@Composable
private fun Tally(dots: List<Dot>, sizes: LiveSizes, colors: PaperColors) = FlowRow(Modifier.padding(top = 8.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(18.dp), Arrangement.spacedBy(4.dp)) {
    for ((verdict, name) in TALLY) {
        val n = dots.count { it.verdict == verdict }
        if (n > 0 || verdict != Verdict.BEST) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(10.dp).drawBehind { drawCircle(colors.of(verdict)) })
            Words("$n $name", Type.liveCaption.sized((sizes.body * SMALL).dp), maxLines = 1) { colors.soft }
        }
    }
}

private val TALLY = listOf(Verdict.BEST to "exceptional", Verdict.GOOD to "good", Verdict.FINE to "fine", Verdict.BAD to "bad")

private fun LazyListScope.part(name: String, groups: List<Group>, lessons: LessonBook, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions) {
    if (groups.isEmpty()) return
    item(name) { Heading(name, sizes, colors) }
    items(groups, key = { it.title }) { GroupItem(it, lessons, sizes, colors, actions) }
}

@Composable
private fun GroupItem(group: Group, lessons: LessonBook, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions) =
    Unfolds(group.title, group.tip, group.count, sizes, colors) {
        Times(group.remarks.map { it.momentMs }, sizes, colors, actions, Modifier.padding(bottom = BETWEEN)) {
            if (group.lesson != null) Box(Modifier.heightIn(min = 48.dp).pressable { actions.openLesson(group.lesson) }, contentAlignment = Alignment.Center) {
                Words("Practise ${lessons.lesson(group.lesson)?.title?.lowercase() ?: "this"}", Type.live.copy(textDecoration = TextDecoration.Underline).sized(sizes.body.dp)) { colors.ink }
            }
        }
    }

/** A line of a list that opens in place on a press, to show what is [inside]. */
@Composable
internal fun Unfolds(title: String, line: String?, right: String?, sizes: LiveSizes, colors: PaperColors, inside: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) -90f else 90f, settle(), label = "chevron")
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().pressable(clickLabel = if (open) "close" else "open") { open = !open }.semantics(mergeDescendants = true) { stateDescription = if (open) "Open" else "Closed" }.padding(vertical = BETWEEN),
            Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Words(title, Type.live.sized((sizes.body * 1.06f).dp)) { colors.ink }
                line?.let { Words(it, Type.liveBody.sized((sizes.body * SMALL).dp), Modifier.padding(top = TO_LINE)) { colors.soft } }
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
