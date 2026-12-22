package dev.cardiag.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** How a [BigButton] looks while it can be pressed: solid ink with paper words, or outlined in ink. */
internal enum class Face { FILLED, OUTLINED }

/**
 * The big button of the reference page, the one at the foot of a screen: [words] in the middle, with an [icon] before
 * them. Its [modifier] gives its size. Not [enabled], it is a flat grey slab with faint words, never mistaken for an
 * outlined button (D54).
 */
@Composable
internal fun BigButton(words: String, face: Face, inks: Inks, modifier: Modifier, enabled: Boolean = true, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    val ink: () -> Color = when {
        !enabled -> ({ faint(inks) })
        face == Face.FILLED -> ({ inks.paper })
        else -> ({ inks.ink })
    }
    Row(
        modifier.pressable(enabled = enabled, onClick = onClick).then(if (enabled) Modifier.buttonFace(face == Face.FILLED) { inks.ink } else Modifier.slab(inks)),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Image(painterResource(it), null, colorFilter = ColorFilter.tint(ink())) }
        Words(words, Type.button.copy(textAlign = TextAlign.Center)) { ink() }
    }
}

/** A disabled button: a flat grey slab with faint words, never mistaken for an outlined one (D54). */
private fun Modifier.slab(inks: Inks) = drawBehind { drawRoundRect(inks.rule.copy(alpha = .45f), cornerRadius = CornerRadius(4.dp.toPx())) }

/** The faint words on a [slab]. */
private fun faint(inks: Inks) = inks.soft.copy(alpha = .55f)
