package dev.cardiag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cardiag.coach.CoachState
import dev.cardiag.recording.LiveSource
import kotlinx.coroutines.flow.StateFlow

/**
 * Halfclutch in a small window over another app (D64): whether it is recording and for how long, and under it what the
 * coach said last, or what failed. Nothing else. Drawn for a window 236 dp wide, and scaled to the one there is.
 */
@Composable
fun PipScreen(car: LiveSource, coach: StateFlow<CoachState>, live: LiveModel, nowMs: () -> Long) {
    val colors = paperColors()
    val state by car.state.collectAsStateWithLifecycle()
    val coaching by coach.collectAsStateWithLifecycle()
    val unit = LocalWindowInfo.current.containerSize.width / LocalDensity.current.density / DRAWN_WIDTH
    val time by ticking(200, state) { pipTime(state, live.pausedAtMs, nowMs()) }
    val words by ticking(200, listOf(state, coaching)) { pipWords(state, coaching, live.ended, live.troubleSinceMs, nowMs(), live.coachSetMs) }
    // CardiagScreen, which keeps the screen on, is gone while the window shows
    Box(Modifier.fillMaxSize().then(if (state.keepsAwake) Modifier.keepScreenOn() else Modifier).drawBehind { drawRect(colors.paper) }.padding(horizontal = (14 * unit).dp, vertical = (12 * unit).dp)) {
        val lit = if (state.recording && !state.paused) colors.red else colors.soft
        Row(horizontalArrangement = Arrangement.spacedBy((5 * unit).dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.recording) Spacer(Modifier.size((8 * unit).dp).drawBehind { drawCircle(lit) })
            Words(time, Type.live.sized((14 * unit).dp), maxLines = 1) { lit }
        }
        val measurer = rememberTextMeasurer()
        Spacer(Modifier.padding(top = (17 * unit).dp).fillMaxSize().semantics { text = AnnotatedString(words) }.drawWithCache {
            val across = Constraints(maxWidth = size.width.toInt())
            lateinit var set: TextLayoutResult
            fitted(LARGEST) {
                set = measurer.measure(words, Type.live.sized((it * unit).dp, this), constraints = across)
                set.size.height <= size.height
            }
            onDrawBehind { drawText(set, colors.ink, Offset(0f, (size.height - set.size.height).coerceAtLeast(0f) / 2)) }
        })
    }
}

private const val DRAWN_WIDTH = 236f
private const val LARGEST = 19f
