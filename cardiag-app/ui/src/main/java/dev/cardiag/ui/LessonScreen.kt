package dev.cardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.Example
import dev.cardiag.coach.Lesson
import dev.cardiag.coach.spokenLength
import dev.cardiag.recording.RecorderState
import kotlinx.coroutines.flow.StateFlow

/**
 * One lesson, one step deeper than the lessons (D48): its title; Listen, which reads the lesson aloud, or Stop while
 * it does; what to learn; a moment from a sample drive that plays when pressed; what the coach listens for; and at
 * the foot, Practise on the next drive, or Stop the lesson, outlined, while it is the one [chosen] or practised. No
 * score, no check mark, no progress. The example is dimmed and does nothing while an adapter is connected ([examplePlays]).
 */
@Composable
internal fun LessonScreen(lesson: Lesson, chosen: String?, car: RecorderState, reading: StateFlow<Boolean>, actions: ScreenActions) {
    val range = paperRange()
    val inks = remember(range) { Inks.awake(range) }
    Screen(inks) {
        BackBar("Lessons", "Back to the lessons", inks, actions::back)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = MARGIN)) {
            Words(lesson.title, Type.number.copy(fontSize = 34.sp, lineHeight = 35.7.sp), Modifier.padding(top = 2.dp)) { inks.ink }
            Listen(lesson.learn.joinToString(" "), reading, inks, actions)
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in lesson.learn) Words(p, LESSON_BODY) { inks.ink }
            }
            lesson.example?.let { ExampleRow(it, examplePlays(car), inks) { actions.playExample(it.asset) } }
            Words("On the drive, the coach listens for", Type.strong, Modifier.padding(top = 18.dp)) { inks.ink }
            Bullets(lesson.listensFor) { inks.ink }
        }
        val foot = lessonFoot(lesson.id, chosen)
        val stops = chosen == lesson.id
        Box(
            Modifier.padding(start = MARGIN, end = MARGIN, top = 14.dp, bottom = 16.dp).fillMaxWidth().height(72.dp)
                .pressable { if (stops) actions.stopLesson() else actions.practise(lesson.id) }.buttonFace(!stops) { inks.ink },
            contentAlignment = Alignment.Center,
        ) {
            Words(foot, Type.button.copy(textAlign = TextAlign.Center)) { if (stops) inks.ink else inks.paper }
        }
    }
}

/** A lesson's sentences and its review's: a little larger than the summary's lines. */
internal val LESSON_BODY = Type.body.copy(fontSize = 15.5.sp, lineHeight = 23.25.sp)

/** An outlined row: a triangle and Listen, or a square and Stop while reading; how long it takes at its end. */
@Composable
internal fun Listen(text: String, reading: StateFlow<Boolean>, inks: Inks, actions: ScreenActions) {
    val now by reading.collectAsStateWithLifecycle()
    val length = remember(text) { spokenLength(text) }
    Row(
        Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 48.dp)
            .pressable { if (now) actions.stopListening() else actions.listen(text) }.buttonFace(false) { inks.ink }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.size(12.dp, 16.dp).drawBehind {
            if (now) drawRect(inks.ink, Offset(0f, 2.dp.toPx()), Size(12.dp.toPx(), 12.dp.toPx()))
            else drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2); lineTo(0f, size.height); close() }, inks.ink)
        })
        Words(if (now) "Stop" else "Listen", Type.strong, Modifier.weight(1f)) { inks.ink }
        Words(length, ROW_LINE) { inks.soft }
    }
}

/** A small picture of an engine line beside what the moment shows; a press plays it as the sample drive, if it [plays]. */
@Composable
private fun ExampleRow(example: Example, plays: Boolean, inks: Inks, onPlay: () -> Unit) {
    Row(Modifier.padding(top = 14.dp).fillMaxWidth().pressable(plays, clickLabel = "play the example", onClick = onPlay).alpha(if (plays) 1f else .7f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.size(118.dp, 96.dp).thumbnail(inks))
        Column(Modifier.weight(1f)) {
            Words("An example from a sample drive", Type.strong) { if (plays) inks.ink else inks.soft }
            Words(example.line, ROW_LINE) { inks.soft }
        }
    }
}

/**
 * The same picture for every example, not worked out from its clip: a frame, and an engine line that idles, rises
 * in one curve and settles, drawn as a drive's line is.
 */
private fun Modifier.thumbnail(inks: Inks) = drawWithCache {
    val line = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val curve = Path().apply {
        moveTo(w * .08f, h * .72f)
        lineTo(w * .3f, h * .72f)
        cubicTo(w * .48f, h * .72f, w * .5f, h * .3f, w * .68f, h * .32f)
        lineTo(w * .92f, h * .36f)
    }
    onDrawBehind {
        drawRoundRect(inks.range.awake.rule, Offset(line / 2, line / 2), Size(w - line, h - line), CornerRadius(4.dp.toPx()), Stroke(line))
        drawPath(curve, inks.ink, style = Stroke(1.6.dp.toPx()))
    }
}
