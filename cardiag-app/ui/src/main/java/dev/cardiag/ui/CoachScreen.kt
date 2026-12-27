package dev.cardiag.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachMode
import dev.cardiag.coach.CoachState
import dev.cardiag.coach.Lesson
import dev.cardiag.coach.LessonBook
import dev.cardiag.coach.spokenLength
import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.PastDrive
import dev.cardiag.recording.RecorderState
import kotlinx.coroutines.flow.StateFlow

/**
 * The coach (D76): how it goes along, in the same three words and pictures as its button on the main screen, and the
 * lessons it talks about. A press on a lesson turns it on or off; the book beside it opens it.
 */
@Composable
internal fun CoachScreen(lessons: LessonBook, coach: CoachState, actions: ScreenActions) =
    Page("Coach", Back(HOME), actions, "How should I coach you?", blank = { 0f }) { sizes, colors ->
        item("modes") {
            Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
                for (mode in CoachMode.entries) Mode(mode, mode == coach.mode, sizes, colors, Modifier.weight(1f)) { actions.coach(mode) }
            }
        }
        item("does") {
            // as high as the longest of the three, so that the lessons stay where they are
            Box(Modifier.padding(top = 12.dp)) {
                for (mode in CoachMode.entries) Plain(does(mode), sizes, colors.soft, if (mode == coach.mode) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier.alpha(0f).clearAndSetSemantics {})
            }
        }
        item("why") { Tickable("Tell me why", "What a mistake does to the car.", coach.whys, sizes, colors, Modifier.fillMaxWidth().padding(bottom = 10.dp), onChange = actions::tellWhy) }
        item("about") {
            Column {
                Heading("What I talk about", sizes, colors)
                AnimatedVisibility(lessons.lessons.none { it.id in coach.focus }) { Plain("Pick at least one, or I’ll have nothing to say.", sizes, colors.soft, Modifier.padding(bottom = 6.dp)) }
            }
        }
        items(lessons.lessons, key = { it.id }) { LessonRow(it, it.id in coach.focus, sizes, colors, actions) }
    }

private fun does(mode: CoachMode) = when (mode) {
    CoachMode.FEEDBACK -> "I talk you through the drive: what could be better, and what went well."
    CoachMode.POLISH -> "I stay quiet, and speak only when a mistake keeps coming back."
    CoachMode.PASSIVE -> "I say nothing and take notes. The dots show up after the drive."
}

/** One of the three, looking as the button on the main screen does: filled when it is the one. */
@Composable
private fun Mode(mode: CoachMode, chosen: Boolean, sizes: LiveSizes, colors: PaperColors, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.heightIn(min = 72.dp).selectable(chosen, remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton, onClick = onClick).topButton(chosen, colors).padding(vertical = 12.dp),
    Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    val ink = if (chosen) colors.ink else colors.soft
    Image(painterResource(mode.icon), null, Modifier.size(22.dp), colorFilter = ColorFilter.tint(ink))
    Words(mode.title, Type.live.sized(sizes.button.dp), maxLines = 1) { ink }
}

@Composable
private fun LessonRow(lesson: Lesson, on: Boolean, sizes: LiveSizes, colors: PaperColors, actions: ScreenActions) = Row(Modifier.fillMaxWidth()) {
    val name = Letters(lesson.title, sizes.body * LEAD, if (on) colors.ink else colors.soft)
    Tickable(lesson.title, lesson.line, on, sizes, colors, Modifier.weight(1f), Modifier.carried(rememberThing(skillKey(lesson), name, far = FAR))) { actions.talkAbout(lesson.id, it) }
    Box(Modifier.width(48.dp).heightIn(min = 52.dp).absoluteOffset(x = 12.dp).pressable { actions.openLesson(lesson.id) }, contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_book), "Open the lesson: ${lesson.title}", colorFilter = ColorFilter.tint(colors.ink))
    }
}

/** Something to turn on or off: a box to tick, its [title] and a [line] on what it does. */
@Composable
private fun Tickable(title: String, line: String, on: Boolean, sizes: LiveSizes, colors: PaperColors, modifier: Modifier, titled: Modifier = Modifier, onChange: (Boolean) -> Unit) = Row(
    modifier.toggleable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Checkbox, onValueChange = onChange).padding(vertical = BETWEEN),
    Arrangement.spacedBy(14.dp),
) {
    Spacer(Modifier.size(24.dp).drawBehind { tick(on, colors) })
    Column {
        Words(title, Type.live.sized((sizes.body * LEAD).dp), titled) { if (on) colors.ink else colors.soft }
        Words(line, Type.liveBody.sized((sizes.body * SMALL).dp), Modifier.padding(top = TO_LINE)) { colors.soft }
    }
}

/** A box, ticked while [on]. */
private fun DrawScope.tick(on: Boolean, colors: PaperColors) {
    val line = 2.dp.toPx()
    val corner = CornerRadius(4.dp.toPx())
    if (!on) return drawRoundRect(colors.soft, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, Stroke(line))
    drawRoundRect(colors.ink, cornerRadius = corner)
    fun at(x: Float, y: Float) = Offset(x.dp.toPx(), y.dp.toPx())
    drawPath(Path().apply { at(6f, 12.5f).let { moveTo(it.x, it.y) }; at(10.5f, 17f).let { lineTo(it.x, it.y) }; at(18.5f, 8f).let { lineTo(it.x, it.y) } }, colors.paper, style = Stroke(2.5.dp.toPx()))
}

/** By what the name of [lesson] is found in the list and on its page (Carried.kt). */
private fun skillKey(lesson: Lesson) = "skill ${lesson.id}"

/**
 * One lesson (D48, D66): what to do in a sentence, the lesson to listen to or, folded away, to read, what the coach
 * listens for, and how it went on the last drive. The example plays only while no adapter is connected.
 */
@Composable
internal fun LessonScreen(lesson: Lesson, chosen: Boolean, from: DriveInfo?, drives: List<PastDrive>, car: RecorderState, reading: StateFlow<Boolean>, actions: ScreenActions) {
    val now by reading.collectAsStateWithLifecycle()
    val today = today()
    val text = remember(lesson) { lesson.learn.joinToString(" ") }
    val last = remember(lesson, drives, today) { lastTime(lesson, drives, today) }
    val hears = lesson.reasons.filter { !it.aside }
    val bar = listOf(BarButton("Turn ${if (chosen) "off" else "on"} ${lesson.title.lowercase()}") { actions.talkAbout(lesson.id, !chosen) })
    val back = remember(from, today) { if (from == null) Back("Coach") else Back(driveTitle(from, today), "Back to the drive", nameKey(from)) }
    Page(lesson.title, back, actions, lesson.line, bar = bar, key = skillKey(lesson)) { sizes, colors ->
        item {
            Item(
                if (now) "Stop" else "Listen", "Why it matters, and how to do it", sizes, colors,
                Modifier.pressable { if (now) actions.stopListening() else actions.listen(text) }, first = true, right = spokenLength(text).removePrefix("About "),
            )
        }
        lesson.example?.let { example ->
            item {
                val plays = examplePlays(car)
                Item("See an example", if (plays) example.line else "Unplug the adapter to see it.", sizes, colors, Modifier.pressable(plays) { actions.playExample(example.asset) }, dimmed = !plays)
            }
        }
        item {
            Column {
                Heading("I’ll listen for", sizes, colors)
                for (r in hears) Plain(r.title, sizes, colors.ink, Modifier.padding(vertical = 3.dp))
                if (last != null) {
                    Heading("Last time", sizes, colors)
                    Plain(last, sizes, colors.ink)
                }
                Spacer(Modifier.height(14.dp))
            }
        }
        item {
            Unfolds("Read it instead", null, null, sizes, colors) {
                Column(Modifier.padding(bottom = 6.dp)) { for (p in lesson.learn) Plain(p, sizes, colors.soft, Modifier.padding(bottom = 10.dp)) }
            }
        }
    }
}

/** A lesson's example takes the adapter's place, so only while none is connected. */
internal fun examplePlays(car: RecorderState): Boolean = !car.connected
