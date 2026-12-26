package dev.cardiag.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/** The driver's side of a car from the seat, and where the plug goes: DASHSVG of docs/design/app-lab-2026-12-22.html, shape by shape. */
@Composable
internal fun SocketDrawing(colors: PaperColors, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val shapes = remember { Shapes() }
    val style = Type.live.sized(13.dp)
    Spacer(
        modifier.aspectRatio(WIDTH / HEIGHT).semantics {
            role = Role.Image
            contentDescription = "The driver’s side of a car from the seat. The socket is under the dashboard, by the driver’s knees, beside the steering column."
        }.drawWithCache {
            // measured at 1 dp a unit, and drawn with everything else at the drawing's own size
            val where = measurer.measure("The socket, under the dashboard", style)
            val beside = measurer.measure("by the driver’s knees", style)
            onDrawBehind {
                scale(size.width / WIDTH, Offset.Zero) {
                    with(shapes) { draw(colors) }
                    scale(1 / density, Offset(124f, 226f)) { drawText(where, colors.ink, Offset(124f, 226f - where.firstBaseline)) }
                    scale(1 / density, Offset(124f, 243f)) { drawText(beside, colors.soft, Offset(124f, 243f - beside.firstBaseline)) }
                }
            }
        },
    )
}

private const val WIDTH = 346f
private const val HEIGHT = 262f
/** What is empty above the wheel, of the drawing's width. */
internal const val SOCKET_BLANK = (92 - 67 - 7) / WIDTH

private class Shapes {
    private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

    private val dash = path("M0 26H346M0 122H150C158 122 160 134 168 134H290C298 134 300 122 308 122H346")
    private val edge = path("M0 122H150C158 122 160 134 168 134H290C298 134 300 122 308 122H346V131H312C304 131 302 143 290 143H168C156 143 154 131 146 131H0Z")
    private val vents = path("M14 48H84V104H14ZM14 62H84M14 76H84M14 90H84M308 46h30v26h-30zM308 55h30M308 63h30")
    private val dials = path("M176 60a55 34 0 0 1 106 0")
    private val spokes = path("M206 84h46l-5 26h-36zM168.5 86H206M168.5 98H209M252 86H289.5M249 98H289.5M222 110v43M236 110v43")
    private val pedals = path("M188 176h26v20h-26zM224 176h26v20h-26zM268 170h15l3 36h-15zM201 176v-14M237 176v-14M276 170v-12")
    private val socket = path("M118 131h26l-4 12h-18z")
    private val pointer = path("M118 153.5 97.5 175")
    private val port = path("M36 172h56l-7 20H43z")
    private val pins = path("M44.5 178.5h39M47 185.5h34")
    private val plug = path("M39 210h50l-6 17H45zM52 227h24v8H52z")
    private val cable = path("M64 235v20")
    private val up = path("M64 206v-10M59.5 200l4.5-4.5 4.5 4.5")

    /** The lines of a cut surface, across the whole of [edge]. */
    private val hatching = Path().apply { var x = -40f; while (x < WIDTH + 40) { moveTo(x, 150f); lineTo(x + 40, 110f); x += 8.485f } }

    fun DrawScope.draw(c: PaperColors) {
        fun line(shape: Path, color: Color = c.ink, width: Float = 1.4f, dashes: PathEffect? = null) = drawPath(shape, color, style = Stroke(width, join = StrokeJoin.Round, pathEffect = dashes))
        fun filled(shape: Path, fill: Color, color: Color = c.ink, width: Float = 1.4f) { drawPath(shape, fill); line(shape, color, width) }
        line(dash)
        clipPath(edge) { line(hatching, c.soft, .8f) }
        line(edge)
        line(vents, width = 1.1f)
        filled(dials, c.metal)
        val wheel = Offset(229f, 92f)
        drawCircle(c.ink, 67f, wheel, style = Stroke(14f))
        drawCircle(c.metal, 67f, wheel, style = Stroke(11.4f))
        filled(spokes, c.paper)
        filled(pedals, c.metal)
        filled(socket, c.red, c.red)
        drawCircle(c.red, 21f, Offset(131f, 137f), style = Stroke(1.5f))
        line(pointer, c.red, 1.5f)
        drawCircle(c.paper, 50f, Offset(64f, 205f))
        drawCircle(c.red, 50f, Offset(64f, 205f), style = Stroke(1.5f))
        filled(port, c.paper)
        line(pins, width = 3f, dashes = PathEffect.dashPathEffect(floatArrayOf(2.6f, 2.6f)))
        filled(plug, c.ink)
        line(cable, width = 4f)
        line(up, c.red, 2f)
    }
}
