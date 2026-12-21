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

/** The same screen asleep: nothing connected, so grey and dull. */
internal val DayAsleep = PaperColors(
    paper = Color(0xFFE3E1DC), ink = Color(0xFF97958F), soft = Color(0xFF5D5B55), rule = Color(0xFFCBC9C3),
    metal = Color(0xFFD7D5D0), red = Color(0xFFA5A29C), air = Color(0xFFB1AFA9),
)

internal val NightAsleep = PaperColors(
    paper = Color(0xFF17191A), ink = Color(0xFF5B6061), soft = Color(0xFF979C9D), rule = Color(0xFF2A2E2F),
    metal = Color(0xFF212526), red = Color(0xFF555A5B), air = Color(0xFF4A4F50),
)

/** Mixes in plain sRGB, as the reference page does. */
internal fun mix(a: Color, b: Color, amount: Float): Color {
    val k = amount.coerceIn(0f, 1f)
    if (k == 0f) return a
    if (k == 1f) return b
    return Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k)
}

/** Day or night, asleep and awake. */
@Immutable
internal class PaperRange(val asleep: PaperColors, val awake: PaperColors)

private val DayRange = PaperRange(DayAsleep, Day)
private val NightRange = PaperRange(NightAsleep, Night)

@Composable
internal fun paperRange() = if (isSystemInDarkTheme()) NightRange else DayRange

/**
 * The colours of this moment: [alive] goes from asleep (0) to awake (1), and [hot] warms the paper
 * and the first number. Both change with every frame, so **read these only while drawing**: in
 * `drawBehind`, in a canvas, or as the colour of a [Words]. Then a change redraws and rebuilds nothing.
 */
@Immutable
internal class Inks(val range: PaperRange, private val alive: () -> Float, private val hot: () -> Float) {
    val ink get() = mix(range.asleep.ink, range.awake.ink, alive())
    val soft get() = mix(range.asleep.soft, range.awake.soft, alive())
    val red get() = mix(range.asleep.red, range.awake.red, alive())
    val rule get() = mix(range.asleep.rule, range.awake.rule, alive())

    /** The background. The whole of it warms a little when the engine works hard. */
    val paper get() = mix(mix(range.asleep.paper, range.awake.paper, alive()), red, hot() * TINT)

    /** From ink to red with the engine's heat. */
    val heated get() = mix(ink, red, hot())

    companion object {
        const val TINT = .13f

        /** Always awake, for what is the user's with or without an adapter. */
        fun awake(range: PaperRange) = Inks(range, { 1f }, { 0f })
    }
}
