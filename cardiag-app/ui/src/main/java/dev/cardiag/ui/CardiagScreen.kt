package dev.cardiag.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.recording.LiveSource
import dev.cardiag.recording.PastDrive
import dev.cardiag.ui.engine.EngineState
import dev.cardiag.words.Hearing

/** The whole app: the live car; one step deeper the list of past drives; and one deeper still, a past drive. */
@Composable
fun CardiagScreen(
    car: LiveSource, hearing: Hearing, engine: EngineState, nowMs: () -> Long,
    drives: List<PastDrive>, sharing: Sharing, drivesShown: Boolean, replay: Replay?, actions: ScreenActions,
) {
    val state by car.state.collectAsStateWithLifecycle()
    val playing = replay?.player?.playing?.collectAsStateWithLifecycle()?.value ?: false
    // so that Back leads to the same place in the list
    val kept = rememberSaveableStateHolder()
    AnimatedContent(
        Place(if (replay != null) 2 else if (drivesShown) 1 else 0, replay),
        if (state.keepsAwake || playing) Modifier.keepScreenOn() else Modifier,
        transitionSpec = {
            val side = if (targetState.depth < initialState.depth) -1 else 1
            (slideInHorizontally(settle()) { it / 6 * side } + fadeIn(settle())) togetherWith (slideOutHorizontally(settle()) { -it / 6 * side } + fadeOut(settle()))
        },
        contentKey = { it.depth },
        label = "screen",
    ) { place ->
        when (place.depth) {
            0 -> LiveScreen(car, hearing, engine, nowMs, actions)
            1 -> kept.SaveableStateProvider("drives") { DrivesScreen(drives, sharing, actions) }
            else -> place.replay?.let { ReplayScreen(it, drives.firstOrNull { d -> d.info.id == it.player.drive.id }?.shape, state, nowMs, actions::closeDrive) }
        }
    }
}

/** How deep the user is, and the drive being played when that deep. */
private data class Place(val depth: Int, val replay: Replay?)

/** How things move into place: quickly, then gently, as on the reference page. */
internal fun <T> settle() = tween<T>(280, easing = CubicBezierEasing(.16f, 1f, .3f, 1f))
