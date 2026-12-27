package dev.cardiag.ui.engine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import dev.cardiag.ui.LiveSizes
import dev.cardiag.ui.PaperColors
import dev.cardiag.ui.R
import dev.cardiag.ui.Type
import dev.cardiag.ui.Words
import dev.cardiag.ui.sized
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The see-through car, live or of a past drive, in the view of [choice] (D78): swiped sideways or tapped for the next
 * one. The last view is the engine's own drawing, which one zooms into. The view moves by itself, so that it can be
 * changed while the drive is paused and nothing else is drawn. [still]: animations are off.
 */
@Composable
internal fun SeeThroughCar(state: EngineState, choice: CarViewChoice, colors: PaperColors, still: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val car = remember(colors) { CarPainter(colors, ResourcesCompat.getFont(context, R.font.barlow_condensed_semibold)) }
    val engine = rememberEnginePainter(colors)
    LaunchedEffect(choice, still) {
        snapshotFlow { !choice.held && choice.moves }.collect { goes ->
            if (!goes) return@collect
            if (still) { choice.go(choice.shown, atOnce = true); return@collect }
            var last = withFrameNanos { it }
            while (!choice.held && choice.moves) withFrameNanos { choice.step(((it - last) / 1e9f).coerceAtMost(.05f)); last = it }
        }
    }
    val what = if (choice.shown == CarView.ENGINE) "The engine, moving with the real one" else "The car, seen through, ${choice.shown.title}"
    Canvas(
        modifier.preferredFrameRate(FRAMES_PER_SECOND).semantics {
            role = Role.Image
            contentDescription = what
            onClick("Next view") { choice.next(still); true }
        }.pointerInput(choice, still) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val unit = min(size.width / CarScene.WIDTH, size.height / CarScene.HEIGHT)
                if (unit <= 0) return@awaitEachGesture // no room for the car, though a touch near it still comes here
                choice.hold()
                var lifted = false
                try {
                    while (true) {
                        val finger = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                        if (finger.isConsumed) break
                        choice.drag((finger.position.x - down.position.x) / unit, (finger.position.y - down.position.y) / unit)
                        if (finger.changedToUp()) { lifted = true; break }
                        if (!finger.pressed) break
                    }
                } finally {
                    choice.letGo(lifted, still)
                }
            }
        },
    ) {
        state.frame // read here, so that a new frame draws again
        val at = choice.at
        val scale = min(size.width / CarScene.WIDTH, size.height / CarScene.HEIGHT)
        if (scale <= 0) return@Canvas
        val shift = (size.width - CarScene.WIDTH * scale) / 2
        val drawn = car.scene.engineDrawn(at)
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.translate(shift, 0f)
            canvas.scale(scale, scale)
            if (drawn < 1) {
                car.prepare(scale)
                canvas.save()
                canvas.clipRect(0f, 0f, CarScene.WIDTH, CarScene.HEIGHT)
                car.draw(canvas, at, state.pose, choice.moves, narrow = shift >= 1)
                canvas.restore()
            }
            if (drawn > 0) {
                val fades = drawn < 1
                if (fades) { canvas.saveLayerAlpha(-shift / scale, 0f, CarScene.WIDTH + shift / scale, CarScene.HEIGHT, (drawn * 255).roundToInt()); canvas.drawColor(car.paperColor) }
                engine.prepare(scale, edgeAt = -shift / scale)
                engine.engine(
                    canvas, state.latest, state.crank, state.turned, state.shakeX * drawn, state.shakeY * drawn, state.cylinders, state.dots, state.hot * LIVE_HEAT, gasHot = state.hot,
                )
                if (fades) canvas.restore()
            }
            canvas.restore()
        }
    }
}

/** The name of the view of [choice], and a dot for each view there is. */
@Composable
internal fun ViewName(choice: CarViewChoice, sizes: LiveSizes, colors: PaperColors, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        // the car above says it too, so nothing here is for a screen reader
        Words(choice.shown.title, Type.strong.sized(sizes.name.dp), Modifier.weight(1f).clearAndSetSemantics { }, maxLines = 1) { colors.soft }
        for (view in CarView.entries) Spacer(Modifier.size(7.dp).drawBehind { drawCircle(if (view == choice.shown) colors.ink else lerp(colors.paper, colors.ink, .25f)) })
    }
}
