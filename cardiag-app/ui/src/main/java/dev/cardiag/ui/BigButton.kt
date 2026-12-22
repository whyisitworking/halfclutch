package dev.cardiag.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** How a [BigButton] looks while it is [lit]: solid ink with paper words, or outlined in ink. */
internal enum class Face { FILLED, OUTLINED }

/**
 * How a [BigButton] looks while it is not lit. The callers keep the looks they had until one is chosen (M4):
 * a flat grey slab with faint words, never mistaken for an outlined button (D54), or the soft outline of the car asleep.
 */
internal enum class Off { SLAB, ASLEEP }

/**
 * The big button of the reference page, the one at the foot of a screen: [words] in the middle, with an [icon], or a
 * red [dot] for Record, before them and a [hint] under them. Its [modifier] gives its size. [enabled] is whether it can
 * be pressed, and [lit] how it looks; they are the same but on the live car, whose button is pressed while asleep.
 * While [announce] is true its words are read out as they change; null leaves them as any words. A hold, if [onHold] is given, does something else.
 */
@Composable
internal fun BigButton(
    words: String, face: Face, inks: Inks, modifier: Modifier, enabled: Boolean = true, lit: Boolean = enabled, off: Off = Off.SLAB,
    @DrawableRes icon: Int? = null, dot: Boolean = false, hint: String? = null, announce: Boolean? = null,
    holdLabel: String? = null, onHold: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val ink: () -> Color = when {
        lit -> if (face == Face.FILLED) ({ inks.paper }) else ({ inks.ink })
        off == Off.SLAB -> ({ faint(inks) })
        else -> ({ inks.soft })
    }
    Row(
        modifier.pressable(enabled = enabled, holdLabel = holdLabel, onHold = onHold, onClick = onClick).then(
            when {
                lit -> Modifier.buttonFace(face == Face.FILLED) { inks.ink }
                off == Off.SLAB -> Modifier.slab(inks)
                else -> Modifier.buttonFace(false) { inks.soft }
            },
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) Spacer(Modifier.size(18.dp).drawBehind { drawCircle(inks.red) })
        icon?.let { Image(painterResource(it), null, colorFilter = ColorFilter.tint(ink())) }
        val told = if (announce == null) Modifier else Modifier.semantics { if (announce) liveRegion = LiveRegionMode.Polite }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Words(words, Type.button.copy(textAlign = TextAlign.Center), told) { ink() }
            hint?.let { Words(it, Type.hint) { ink() } }
        }
    }
}

/** A disabled button: a flat grey slab with faint words, never mistaken for an outlined one (D54). */
private fun Modifier.slab(inks: Inks) = drawBehind { drawRoundRect(inks.rule.copy(alpha = .45f), cornerRadius = CornerRadius(4.dp.toPx())) }

/** The faint words on a [slab]. */
private fun faint(inks: Inks) = inks.soft.copy(alpha = .55f)
