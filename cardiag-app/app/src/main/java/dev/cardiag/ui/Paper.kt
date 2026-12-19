package dev.cardiag.ui

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.cardiag.R
import kotlin.math.roundToInt
import kotlin.random.Random

/** The colours of the approved design (D32). */
@Immutable
data class PaperColors(
    val paper: Color,
    val ink: Color,
    val soft: Color,
    val rule: Color,
    val metal: Color,
    val red: Color,
    val air: Color,
    val grain: Boolean,
) {
    /** Ink at 0, red at 1: how hard the engine is working. */
    fun heat(amount: Float): Color = mix(ink, red, amount)
}

val Day = PaperColors(
    paper = Color(0xFFECE7DB), ink = Color(0xFF14181A), soft = Color(0xFF48483F), rule = Color(0xFFB8B2A2),
    metal = Color(0xFFCFC9B9), red = Color(0xFFD9381E), air = Color(0xFF4D7690), grain = true,
)

val Night = PaperColors(
    paper = Color(0xFF121617), ink = Color(0xFFDFE2D8), soft = Color(0xFFA3ABA6), rule = Color(0xFF363D3E),
    metal = Color(0xFF283032), red = Color(0xFFF0553A), air = Color(0xFF7FA9C2), grain = false,
)

/** Mixes in plain sRGB, as the approved drawings do. */
fun mix(a: Color, b: Color, amount: Float): Color {
    val k = amount.coerceIn(0f, 1f)
    if (k == 0f) return a
    if (k == 1f) return b
    return Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k)
}

/** One [size] x [size] tile of grained paper that repeats without a seam. Always the same for the same colour. */
internal fun grainPixels(paper: Color, size: Int): IntArray {
    val random = Random(7)
    val octaves = listOf(size / 4 to .45f, size / 2 to .3f, size to .25f).map { (cells, weight) ->
        Triple(cells, weight, FloatArray(cells * cells) { random.nextFloat() })
    }
    fun noise(x: Int, y: Int): Float {
        var sum = 0f
        for ((cells, weight, grid) in octaves) {
            val px = x.toFloat() * cells / size
            val py = y.toFloat() * cells / size
            val x0 = px.toInt(); val y0 = py.toInt()
            val fx = px - x0; val fy = py - y0
            fun g(i: Int, j: Int) = grid[(j % cells) * cells + i % cells]
            val top = g(x0, y0) + (g(x0 + 1, y0) - g(x0, y0)) * fx
            val bottom = g(x0, y0 + 1) + (g(x0 + 1, y0 + 1) - g(x0, y0 + 1)) * fx
            sum += weight * (top + (bottom - top) * fy)
        }
        return sum
    }
    return IntArray(size * size) { i ->
        val strength = (.9f * noise(i % size, i / size) - .33f).coerceIn(0f, 1f) * .22f
        fun channel(base: Float, fibre: Float) = (base * (1 - strength * (1 - fibre)) * 255).roundToInt().coerceIn(0, 255)
        (0xFF shl 24) or (channel(paper.red, .36f) shl 16) or (channel(paper.green, .31f) shl 8) or channel(paper.blue, .22f)
    }
}

val LocalPaper: ProvidableCompositionLocal<PaperColors> = staticCompositionLocalOf { Day }

/** Paints paper, grain included. Drawings use it to cover things the way paper would. */
val LocalPaperBrush: ProvidableCompositionLocal<Brush> = staticCompositionLocalOf { SolidColor(Day.paper) }

/** The grain tile itself, for drawings made outside Compose. Null when the paper has no grain. */
val LocalPaperTile: ProvidableCompositionLocal<Bitmap?> = staticCompositionLocalOf { null }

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
fun CardiagTheme(night: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (night) Night else Day
    val tile = remember(colors) {
        if (colors.grain) Bitmap.createBitmap(grainPixels(colors.paper, TILE), TILE, TILE, Bitmap.Config.ARGB_8888) else null
    }
    val brush = remember(tile, colors) {
        if (tile == null) SolidColor(colors.paper)
        else ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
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
    CompositionLocalProvider(LocalPaper provides colors, LocalPaperBrush provides brush, LocalPaperTile provides tile) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}

@Composable
fun Modifier.paperBackground(): Modifier = background(LocalPaperBrush.current)

private const val TILE = 512
