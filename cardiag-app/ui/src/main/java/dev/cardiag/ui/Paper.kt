package dev.cardiag.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import dev.cardiag.coach.Verdict

/** One set of colours. Paper means a plain, warm off-white, or near-black at night: no texture (D32). */
@Immutable
internal data class PaperColors(val paper: Color, val ink: Color, val soft: Color, val rule: Color, val metal: Color, val red: Color, val air: Color, val scrim: Color = Color(0x52141819),
    /** How what was done went (D76): red below the line, yellow on it, green above, and the best of all. */
    val bad: Color = Color(0xFFC8321A), val fine: Color = Color(0xFFD79A00), val good: Color = Color(0xFF1F8A5B), val best: Color = Color(0xFF8E6FD0),
) {
    fun of(verdict: Verdict) = when (verdict) { Verdict.BAD -> bad; Verdict.FINE -> fine; Verdict.GOOD -> good; Verdict.BEST -> best }
}

internal val Day = PaperColors(
    paper = Color(0xFFF3EFE6), ink = Color(0xFF14181A), soft = Color(0xFF48483F), rule = Color(0xFFBDB8AA),
    metal = Color(0xFFD8D3C6), red = Color(0xFFD9381E), air = Color(0xFF4D7690),
)

internal val Night = PaperColors(
    paper = Color(0xFF121617), ink = Color(0xFFDFE2D8), soft = Color(0xFFA3ABA6), rule = Color(0xFF363D3E),
    metal = Color(0xFF283032), red = Color(0xFFF0553A), air = Color(0xFF7FA9C2),
    bad = Color(0xFFF0553A), fine = Color(0xFFD9A62E), good = Color(0xFF4FB477), best = Color(0xFFAB92EC),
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

/** The [colors], as the scans' screens hand them on. */
@Immutable
internal class Inks(val colors: PaperColors) {
    val ink get() = colors.ink
    val soft get() = colors.soft
    val red get() = colors.red
    val rule get() = colors.rule
    val paper get() = colors.paper
}
