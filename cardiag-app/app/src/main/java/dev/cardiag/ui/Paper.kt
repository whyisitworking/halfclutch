package dev.cardiag.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.cardiag.R

/** The colours of the approved design. Paper means a plain, warm off-white: no texture (D32). */
@Immutable
data class PaperColors(
    val paper: Color,
    val ink: Color,
    val soft: Color,
    val rule: Color,
    val metal: Color,
    val red: Color,
    val air: Color,
) {
    /** Ink at 0, red at 1: how hard the engine is working. */
    fun heat(amount: Float): Color = mix(ink, red, amount)
}

val Day = PaperColors(
    paper = Color(0xFFF3EFE6), ink = Color(0xFF14181A), soft = Color(0xFF48483F), rule = Color(0xFFBDB8AA),
    metal = Color(0xFFD8D3C6), red = Color(0xFFD9381E), air = Color(0xFF4D7690),
)

val Night = PaperColors(
    paper = Color(0xFF121617), ink = Color(0xFFDFE2D8), soft = Color(0xFFA3ABA6), rule = Color(0xFF363D3E),
    metal = Color(0xFF283032), red = Color(0xFFF0553A), air = Color(0xFF7FA9C2),
)

/** The same screen asleep: nothing connected, so grey and dull. */
val DayAsleep = PaperColors(
    paper = Color(0xFFE3E1DC), ink = Color(0xFF97958F), soft = Color(0xFF5D5B55), rule = Color(0xFFCBC9C3),
    metal = Color(0xFFD7D5D0), red = Color(0xFFA5A29C), air = Color(0xFFB1AFA9),
)

val NightAsleep = PaperColors(
    paper = Color(0xFF17191A), ink = Color(0xFF5B6061), soft = Color(0xFF979C9D), rule = Color(0xFF2A2E2F),
    metal = Color(0xFF212526), red = Color(0xFF555A5B), air = Color(0xFF4A4F50),
)

/** From asleep (0) to awake (1). */
fun mix(a: PaperColors, b: PaperColors, amount: Float) = when (amount) {
    0f -> a
    1f -> b
    else -> PaperColors(
        mix(a.paper, b.paper, amount), mix(a.ink, b.ink, amount), mix(a.soft, b.soft, amount), mix(a.rule, b.rule, amount),
        mix(a.metal, b.metal, amount), mix(a.red, b.red, amount), mix(a.air, b.air, amount),
    )
}

/** Mixes in plain sRGB, as the approved drawings do. */
fun mix(a: Color, b: Color, amount: Float): Color {
    val k = amount.coerceIn(0f, 1f)
    if (k == 0f) return a
    if (k == 1f) return b
    return Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k)
}

/** The colours of the moment, somewhere between asleep and awake. */
val LocalPaper: ProvidableCompositionLocal<PaperColors> = staticCompositionLocalOf { Day }

/** Both ends of it, for the drawing, which wakes by itself. */
class PaperRange(val asleep: PaperColors, val awake: PaperColors)

val LocalPaperRange: ProvidableCompositionLocal<PaperRange> = staticCompositionLocalOf { PaperRange(DayAsleep, Day) }

val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)
val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
)

@Composable
fun CardiagTheme(night: Boolean = isSystemInDarkTheme(), alive: Float = 1f, content: @Composable () -> Unit) {
    val range = remember(night) { if (night) PaperRange(NightAsleep, Night) else PaperRange(DayAsleep, Day) }
    val colors = mix(range.asleep, range.awake, alive)
    val base = if (night) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = colors.ink, onPrimary = colors.paper, background = colors.paper, onBackground = colors.ink,
        surface = colors.paper, onSurface = colors.ink, onSurfaceVariant = colors.soft,
        outline = colors.ink, outlineVariant = colors.rule, error = colors.red,
    )
    val type = Typography().run {
        fun TextStyle.barlow() = copy(fontFamily = Barlow)
        copy(
            bodyLarge = bodyLarge.barlow(), bodyMedium = bodyMedium.barlow(), bodySmall = bodySmall.barlow(),
            labelLarge = labelLarge.barlow(), labelMedium = labelMedium.barlow(), labelSmall = labelSmall.barlow(),
            titleLarge = titleLarge.barlow(), titleMedium = titleMedium.barlow(), titleSmall = titleSmall.barlow(),
        )
    }
    CompositionLocalProvider(LocalPaper provides colors, LocalPaperRange provides range) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
