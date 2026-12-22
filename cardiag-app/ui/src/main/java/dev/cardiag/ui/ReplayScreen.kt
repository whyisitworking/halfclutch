package dev.cardiag.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.DriveCoach
import dev.cardiag.recording.DrivePlayer
import dev.cardiag.recording.DriveShape
import dev.cardiag.recording.RecorderState
import dev.cardiag.ui.engine.EngineState
import kotlinx.coroutines.flow.StateFlow

/** A past drive being played, and the engine that shows it. */
class Replay(val player: DrivePlayer) {
    internal val engine = EngineState(player, momentAt = player::advance, isWaiting = player::waiting)

    /** Shows another moment at once, even where the screen is drawn only once a second, and stays on it until the player is let go. */
    internal fun show(atMs: Long) {
        player.hold(atMs)
        engine.advance(0f, SystemClock.elapsedRealtime())
    }
}

/**
 * A past drive, played: the engine, its speed line and its numbers, with a way back above it and a way to move through it below. When
 * the coach said something about it, its engine-off line stands in the sentence's place.
 */
@Composable
internal fun ReplayScreen(replay: Replay, shape: DriveShape?, coach: DriveCoach?, live: RecorderState, nowMs: () -> Long, fromCar: Boolean, open: Boolean, reading: StateFlow<Boolean>, actions: ScreenActions) {
    val player = replay.player
    val readout = ticking(200, replay) { replayReadout(player.snapshot(), replay.engine.hot, player.waiting) }
    val recording = ticking(200, live) { recordingElsewhere(live, nowMs()) }
    val done = remember(coach) { doneLine(coach?.review, coach?.summary) }
    CarScreen(
        replay.engine, readout,
        top = { inks ->
            val today = today()
            BackBar(remember(player, today) { driveTitle(player.drive, today) }, if (fromCar) "Back to the car" else "Back to history", inks, actions::back) {
                Words(recording.value, Type.medium) { if (live.paused) inks.ink else inks.red }
            }
        },
        bottom = { inks -> Transport(replay, shape, inks) },
        message = { inks -> DriveDoneOr(done, open, coach?.review, coach?.summary, reading, actions, inks) { Message(readout, inks) } },
    )
}

@Composable
private fun Transport(replay: Replay, shape: DriveShape?, inks: Inks) {
    val player = replay.player
    val playing by player.playing.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(start = MARGIN, end = MARGIN, bottom = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SeekBar(replay, shape, inks, Modifier.weight(1f).height(72.dp))
        Box(
            Modifier.size(72.dp).pressable { if (playing) player.pause() else player.play() }
                .semantics { contentDescription = if (playing) "Pause" else "Play" }
                .drawWithCache {
                    val sign = if (playing) pauseSign() else playSign()
                    onDrawBehind {
                        drawRoundRect(inks.ink, cornerRadius = CornerRadius(4.dp.toPx()))
                        translate(size.width / 2, size.height / 2) { drawPath(sign, inks.paper) }
                    }
                },
        )
    }
}

// both signs are drawn around the middle of the button

private fun Density.pauseSign() = Path().apply {
    for (left in listOf(-8, 2)) addRect(Rect(left.dp.toPx(), (-11).dp.toPx(), (left + 6).dp.toPx(), 11.dp.toPx()))
}

private fun Density.playSign() = Path().apply { moveTo((-7.7).dp.toPx(), (-11).dp.toPx()); lineTo(11.dp.toPx(), 0f); lineTo((-7.7).dp.toPx(), 11.dp.toPx()); close() }
