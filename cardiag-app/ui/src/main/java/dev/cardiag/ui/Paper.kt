package dev.cardiag.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** One set of colours. Paper means a plain, warm off-white, or near-black at night: no texture (D32). */
@Immutable
internal data class PaperColors(val paper: Color, val ink: Color, val soft: Color, val rule: Color, val metal: Color, val red: Color, val air: Color, val scrim: Color = Color(0x52141819))

internal val Day = PaperColors(
    paper = Color(0xFFF3EFE6), ink = Color(0xFF14181A), soft = Color(0xFF48483F), rule = Color(0xFFBDB8AA),
    metal = Color(0xFFD8D3C6), red = Color(0xFFD9381E), air = Color(0xFF4D7690),
)

internal val Night = PaperColors(
    paper = Color(0xFF121617), ink = Color(0xFFDFE2D8), soft = Color(0xFFA3ABA6), rule = Color(0xFF363D3E),
    metal = Color(0xFF283032), red = Color(0xFFF0553A), air = Color(0xFF7FA9C2),
)

/** Mixes in plain sRGB, as the reference page does. */
internal fun mix(a: Color, b: Color, amount: Float): Color {
    val k = amount.coerceIn(0f, 1f)
    if (k == 0f) return a
    if (k == 1f) return b
    return Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k)
}

@Composable
internal fun paperColors() = if (isSystemInDarkTheme()) Night else Day

/**
 * The [colors] of this moment: [hot] warms the paper and the first number of a past drive. It changes with every
 * frame, so **read these only while drawing**: in `drawBehind`, in a canvas, or as the colour of a [Words]. Then a
 * change redraws and rebuilds nothing.
 */
@Immutable
internal class Inks(val colors: PaperColors, private val hot: () -> Float = { 0f }) {
    val ink get() = colors.ink
    val soft get() = colors.soft
    val red get() = colors.red
    val rule get() = colors.rule

    /** The background. The whole of it warms a little when the engine works hard. */
    val paper get() = mix(colors.paper, red, hot() * TINT)

    /** From ink to red with the engine's heat. */
    val heated get() = mix(ink, red, hot())

    companion object { const val TINT = .13f }
}
