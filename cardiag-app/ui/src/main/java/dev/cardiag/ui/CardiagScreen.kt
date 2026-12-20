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

/** The whole app: the live car, and one step deeper a past drive. */
@Composable
fun CardiagScreen(
    car: LiveSource, hearing: Hearing, engine: EngineState, nowMs: () -> Long,
    drives: List<PastDrive>, sharing: Sharing, replay: Replay?, actions: ScreenActions,
) {
    val state by car.state.collectAsStateWithLifecycle()
    val playing = replay?.player?.playing?.collectAsStateWithLifecycle()?.value ?: false
    // so that Back leads to the same page and the same place in the list
    val kept = rememberSaveableStateHolder()
    AnimatedContent(
        replay,
        if (state.keepsAwake || playing) Modifier.keepScreenOn() else Modifier,
        transitionSpec = {
            val side = if (targetState == null) -1 else 1
            (slideInHorizontally(settle()) { it / 6 * side } + fadeIn(settle())) togetherWith (slideOutHorizontally(settle()) { -it / 6 * side } + fadeOut(settle()))
        },
        label = "screen",
    ) { shown ->
        if (shown == null) kept.SaveableStateProvider("live") { LiveScreen(car, hearing, engine, nowMs, drives, sharing, actions) }
        else ReplayScreen(shown, drives.firstOrNull { it.info.id == shown.player.drive.id }?.shape, state, nowMs, actions::closeDrive)
    }
}

/** How things move into place: quickly, then gently, as on the reference page. */
internal fun <T> settle() = tween<T>(280, easing = CubicBezierEasing(.16f, 1f, .3f, 1f))
