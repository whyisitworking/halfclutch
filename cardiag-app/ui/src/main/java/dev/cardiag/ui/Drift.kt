package dev.cardiag.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.sign

// How one screen gives way to the next (D71): the old one fades to blank paper, and then the new one comes. What a
// screen shows drifts a little sideways as it does, the nearer the further; its bars stand still and only fade. What
// both have in common goes along instead (Carried.kt).

/** Where a screen is on its way: 1 before it comes, 0 there, -1 gone; to the right, or on the way back ([side]) to the left. */
internal class Way(private val at: State<Float>, private val side: () -> Int) {
    /** What it shows that another screen may show too, by key. */
    val things = HashMap<String, Thing>()

    /** The side it is on, and whether it was coming, gone or there when that was last asked: turned back half way, it goes back the way it came. */
    private var on = 0
    private var stage = 0f

    /** How far beside its place now stands what comes from [far] dp. */
    fun shift(far: Float): Float {
        val now = at.value
        if (now.sign != stage) { stage = now.sign; on = side() }
        return (if (now > 0) now * far else now * LEAVES_FAR.coerceAtMost(far)) * on
    }
}

internal val LocalWay = staticCompositionLocalOf<Way?> { null }

@Composable
internal fun AnimatedVisibilityScope.Drifting(side: () -> Int, content: @Composable () -> Unit) {
    val at = transition.animateFloat({ if (targetState == EnterExitState.Visible) tween(ENTERS_MS, LEAVES_MS, ENTERS) else tween(LEAVES_MS, easing = FastOutLinearInEasing) }, label = "drift") {
        when (it) { EnterExitState.PreEnter -> 1f; EnterExitState.Visible -> 0f; EnterExitState.PostExit -> -1f }
    }
    val way = remember(at) { Way(at, side) }
    val crossing = LocalCrossing.current
    val comes = transition.targetState == EnterExitState.Visible
    LaunchedEffect(way, comes) { if (comes) crossing?.to(way) }
    CompositionLocalProvider(LocalWay provides way, content)
}

/** Comes from [far] dp to the side with its screen, and leaves less far; [within] something that comes from that far itself. */
@Composable
internal fun Modifier.drift(far: Float = FAR, within: Float = 0f): Modifier {
    val way = LocalWay.current ?: return this
    return graphicsLayer { translationX = (way.shift(far) - way.shift(within)).dp.toPx() }
}

/** How far what a screen is about comes from, in dp. */
internal const val FAR = 20f
internal const val LEAVES_MS = 130
internal const val ENTERS_MS = 300
internal val ENTERS = CubicBezierEasing(.16f, 1f, .3f, 1f)
private const val LEAVES_FAR = 8f
