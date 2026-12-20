package dev.cardiag.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.recording.DriveShape

/**
 * The drive's own line, to press or drag along: played in colour, the rest faint, and a tick for
 * each moment the user marked. Below it, where it is and how long the drive is.
 */
@Composable
internal fun SeekBar(replay: Replay, shape: DriveShape?, inks: Inks, modifier: Modifier = Modifier) {
    val player = replay.player
    val marks by player.marks.collectAsStateWithLifecycle()
    val playing by player.playing.collectAsStateWithLifecycle()
    // about one step for each pixel, so it is not drawn again for every frame
    val played by remember(replay) { derivedStateOf { (replay.engine.momentMs * STEPS / player.lengthMs) / STEPS.toFloat() } }
    Column(
        modifier.systemGestureExclusion().pointerInput(replay) {
            awaitEachGesture {
                fun show(x: Float) = replay.show((x / size.width * player.lengthMs).toLong())
                val down = awaitFirstDown()
                show(down.position.x)
                try { horizontalDrag(down.id) { show(it.position.x); it.consume() } } finally { player.letGo() }
            }
        }.clearAndSetSemantics {
            contentDescription = "Place in the drive"
            // a time that changes every second would be read out every second
            stateDescription = if (playing) "Playing" else "${clock(player.positionMs)} of ${clock(player.lengthMs)}"
            progressBarRangeInfo = ProgressBarRangeInfo(played, 0f..1f)
            setProgress { replay.show((it * player.lengthMs).toLong()); player.letGo(); true }
        },
    ) {
        Spacer(Modifier.fillMaxWidth().height(46.dp).driveLine(shape, inks) { played }.drawBehind {
            val tick = Size(2.4.dp.toPx(), 9.dp.toPx())
            for (mark in marks) drawRect(inks.ink, Offset(size.width * mark.tMs / player.lengthMs - tick.width / 2, 0f), tick)
            val x = size.width * played
            drawLine(inks.red, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            drawCircle(inks.red, 5.dp.toPx(), Offset(x, size.height))
        })
        Times(replay, inks)
    }
}

/** On its own, because it is rebuilt every second. */
@Composable
private fun Times(replay: Replay, inks: Inks) {
    val seconds by remember(replay) { derivedStateOf { replay.engine.momentMs / 1_000 } }
    Row(Modifier.fillMaxWidth().padding(top = 5.dp), Arrangement.SpaceBetween) {
        Words(clock(seconds * 1_000), Type.unit) { inks.ink }
        Words(clock(replay.player.lengthMs), Type.unit) { inks.soft }
    }
}

private const val STEPS = 1_000
