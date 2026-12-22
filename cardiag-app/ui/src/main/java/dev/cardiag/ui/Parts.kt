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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.LocalDate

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
    val row = strong.copy(fontSize = 17.sp, lineHeight = 25.5.sp)
    val button = strong.copy(fontSize = 20.sp, lineHeight = 24.sp)

    // Every other size a screen uses, named here so that no screen sets one.

    /** A sheet's title, as the drawing's: Barlow Condensed, 26. Coach, the summary, a lesson's review. */
    val title = number.copy(fontSize = 26.sp, lineHeight = 28.6.sp)
    /** A lesson's title on its page. */
    val lessonTitle = number.copy(fontSize = 34.sp, lineHeight = 35.7.sp)
    /** A lesson's sentences and its review's: a little larger than the summary's lines. */
    val lessonBody = body.copy(fontSize = 15.5.sp, lineHeight = 23.25.sp)
    /** A lesson's title in the list. */
    val lessonRow = row.copy(lineHeight = 22.1.sp)
    /** The grey line under a row's title, as on the reference page. */
    val rowLine = body.copy(fontSize = 14.5.sp, lineHeight = 20.3.sp)
    /** Grey words under a bar: the lessons' lead, a scan's hint, the long sweep's words. */
    val lead = body.copy(lineHeight = 21.75.sp)
    /** Words on a small button: Share in a scan's bar, Yes and No. */
    val smallButton = strong.copy(fontSize = 16.sp)
    /** A summary item's title and its line. */
    val itemTitle = strong.copy(lineHeight = strong.fontSize * 1.35f)
    val itemLine = body.copy(lineHeight = body.fontSize * 1.42f)
    /** A review table's headings, and a measure's name. */
    val tableHead = strong.copy(fontSize = 13.5.sp, textAlign = TextAlign.End)
    val tableLabel = body.copy(lineHeight = body.fontSize * 1.35f)
    /** A scan's status, a step's name and what is under it, a module's id. */
    val status = row.copy(lineHeight = 24.6.sp)
    val step = row.copy(lineHeight = 22.sp)
    val stepDetail = body.copy(lineHeight = 21.sp)
    val moduleId = number.copy(fontSize = 16.sp, lineHeight = 20.sp)
    /** A step's number in its round mark, and the mark of a step that failed. */
    val stepNumber = strong.copy(fontSize = 13.sp, lineHeight = 13.sp)
    val stepFailed = strong.copy(fontSize = 13.sp)

    // The live screen's sizes are LiveSizes', in dp ([sized]), which count the phone's text size themselves.

    private val even = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val live = strong.copy(lineHeight = 1.2.em, lineHeightStyle = even)
    val liveBody = body.copy(lineHeight = 1.4.em, lineHeightStyle = even)
    val liveCaption = live.copy(fontWeight = FontWeight.Medium)
    val liveTime = live.copy(fontFamily = BarlowCondensed)
}

/** This style at [size], whatever the phone's text size: for a screen that has already counted it. */
internal fun TextStyle.sized(size: Dp, density: Density) = with(density) { copy(fontSize = size.toSp()) }

@Composable
internal fun TextStyle.sized(size: Dp) = sized(size, LocalDensity.current)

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

/** The day it is, also once midnight has passed while the screen is shown. */
@Composable
internal fun today(): LocalDate = ticking(1_000, null) { LocalDate.now() }.value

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
