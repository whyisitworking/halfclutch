package dev.cardiag.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)
private val BarlowCondensed = FontFamily(Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold))

/** The text styles of the reference page, website/page.html. */
internal object Type {
    val number = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 36.sp, fontFeatureSettings = "tnum")
    val body = TextStyle(fontFamily = Barlow, fontSize = 15.sp, lineHeight = 22.5.sp, fontFeatureSettings = "tnum")
    val medium = body.copy(fontWeight = FontWeight.Medium)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val unit = body.copy(fontSize = 14.sp, lineHeight = 21.sp)
    val tab = medium.copy(fontSize = 16.sp, lineHeight = 24.sp)
    val openTab = strong.copy(fontSize = 16.sp, lineHeight = 24.sp)
    val row = strong.copy(fontSize = 17.sp, lineHeight = 25.5.sp)
    val button = strong.copy(fontSize = 20.sp, lineHeight = 24.sp)
}

/** Text whose colour is read while drawing, so that a change of colour rebuilds nothing. */
@Composable
internal fun Words(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, color: ColorProducer) =
    BasicText(text, modifier, style, overflow = TextOverflow.Ellipsis, maxLines = maxLines, color = color)

/** Something to press, and perhaps to hold. It fades a little under the finger, as on the reference page. */
@Composable
internal fun Modifier.pressable(enabled: Boolean = true, clickLabel: String? = null, holdLabel: String? = null, onHold: (() -> Unit)? = null, onClick: () -> Unit): Modifier {
    val touches = remember { MutableInteractionSource() }
    val pressed = touches.collectIsPressedAsState()
    return graphicsLayer { alpha = if (pressed.value) .8f else 1f }
        .combinedClickable(touches, indication = null, enabled = enabled, role = Role.Button, onClickLabel = clickLabel, onLongClickLabel = holdLabel, onLongClick = onHold, onClick = onClick)
}

/** Follows one part of a state, so that whoever uses it is rebuilt only when that part changes. */
@Composable
internal fun <T, R> State<T>.part(of: (T) -> R): State<R> = remember(this) { derivedStateOf { of(value) } }

/** Reads a value again every [everyMs] while the screen can be seen, and at once when [key] changes. */
@Composable
internal fun <T> ticking(everyMs: Long, key: Any?, read: () -> T): State<T> {
    val owner = LocalLifecycleOwner.current
    val state = remember(key) { mutableStateOf(Snapshot.withoutReadObservation(read)) }
    LaunchedEffect(owner, key) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(everyMs)
                state.value = read()
            }
        }
    }
    return state
}
