package dev.cardiag.ui.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.zip.GZIPInputStream
import kotlin.math.abs

/** Holds the app's car to the web demo's: website/car-shapes.mjs writes down what car.js draws. */
class CarSceneTest {
    private val inks = CarInks(paper = rgb(0xF3EFE6), ink = INK, soft = rgb(0x48483F), red = rgb(0xD9381E), metal = rgb(0xD8D3C6), air = rgb(0x4D7690))
    private val scene = CarScene(inks)

    private fun pose(name: String) = CarPose().apply {
        crank = -1.0; running = true
        if (name == "pulling") { gear = 2; pedal = .6f; load = .7f; leverX = -1f; leverY = -1f; crank += 7.9 / TURN; swept = (.5 / TURN).toFloat(); hot = .8f; wheel = 1.3; road = 12.7 }
        else { gear = null; clutch = 1f; brake = 1f; leverY = .4f; crank += 10.2 / TURN; swept = (.1 / TURN).toFloat(); hot = .02f; wheel = 4.0; road = 3.1 }
    }

    private class Mark(val what: String, val color: Int, val alpha: Float, val width: Float, val xy: List<Float>)

    /** What [scene] would put on the paper, in order. */
    private fun drawn(): List<Mark> = buildList {
        for (place in 0 until scene.count) {
            if (place == scene.beforeBody) add(Mark("body", 0, 0f, 0f, emptyList()))
            val i = scene.shape(place)
            val points = (scene.from[scene.first[i]] until scene.from[scene.first[i + 1]]).map { scene.xy[it] }
            if (scene.fillAlpha[i] > 0) add(Mark("f", scene.fills[i], scene.fillAlpha[i], 0f, points))
            if (scene.strokeAlpha[i] > 0) add(Mark("s", scene.strokes[i], scene.strokeAlpha[i], scene.width[i], points))
        }
    }

    private fun same(where: String, expected: String, got: Mark) {
        val (what, color, alpha, width, points) = expected.split('|')
        assertEquals("$where: $expected", what.removePrefix("b"), got.what)
        val xy = points.split(' ').flatMap { it.drop(1).split(',') }.map { it.toFloat() }
        assertEquals("$where: points of $expected", xy.size, got.xy.size)
        for (k in xy.indices) if (abs(xy[k] - got.xy[k]) > .02f + abs(xy[k]) * 1e-4f) fail("$where: point $k is ${got.xy[k]} in $expected")
        assertEquals("$where: opacity of $expected", alpha.toFloat(), got.alpha, .0002f)
        assertEquals("$where: width of $expected", width.toFloat(), got.width, .011f)
        val rgb = color.split(',').map { it.toInt() }
        for (k in 0..2) assertEquals("$where: colour of $expected", rgb[k].toFloat(), (got.color shr (16 - 8 * k) and 0xFF).toFloat(), 1f)
    }

    /** Two pale panels at one depth may change places: there the rounding of the last digit decides. */
    private fun inOrder(where: String, expected: List<String>, got: List<Mark>) {
        val left = expected.toMutableList()
        for ((i, mark) in got.withIndex()) {
            if (left.isEmpty()) break
            val at = (0 until minOf(3, left.size)).firstOrNull { k -> (k == 0 || mark.what == "f" && mark.alpha < .2f) && try { same(where, left[k], mark); true } catch (_: AssertionError) { false } }
            if (at == null) same("$where, shape $i", left[0], mark) else left.removeAt(at)
        }
    }

    @Test fun everyShapeIsTheDemos() {
        val lines = GZIPInputStream(javaClass.getResourceAsStream("/car-shapes.txt.gz")).bufferedReader().readLines()
        val starts = lines.indices.filter { lines[it].startsWith("scene|") }
        assertEquals(12, starts.size)
        for ((k, start) in starts.withIndex()) {
            val (_, name, at) = lines[start].split('|')
            val where = "$name at $at"
            val all = lines.subList(start + 1, starts.getOrElse(k + 1) { lines.size })
            scene.lay(at.toFloat(), pose(name))
            val shapes = all.filter { it[0] == 'f' || it[0] == 's' && it[1] == '|' }
            val got = drawn().filter { it.what != "body" }
            inOrder(where, shapes, got)
            assertEquals(where, shapes.size, got.size)
            val laid = all.indexOfFirst { it.startsWith("body|") }
            if (laid >= 0) assertEquals("$where: the body comes after", all.subList(0, laid).count { it[0] == 'f' || it[0] == 's' && it[1] == '|' }, drawn().indexOfFirst { it.what == "body" })

            val knob = all.find { it.startsWith("knob|") }
            assertEquals(where, knob != null, scene.knobSeen)
            if (knob != null) knob.drop(5).split(',').map { it.toFloat() }.let { (x, y) -> assertEquals(where, x, scene.knobX, .02f); assertEquals(where, y, scene.knobY, .02f) }

            val body = all.filter { it.startsWith("bf|") }
            if (body.isEmpty()) continue
            scene.body(at.toFloat())
            assertEquals(where, body.size, scene.bodyCount)
            for (i in body.indices) same("$where, body $i", body[i], Mark("f", scene.bodyColor[i], 1f, 0f, (0..7).map { scene.bodyXy[8 * i + it] }))
        }
    }

    @Test fun noGearKnownLeavesAllGearsPale() {
        fun inkedPieces(gear: Int?): Int {
            scene.lay(1f, pose("pulling").apply { this.gear = gear; load = 0f })
            return (0 until scene.count).count { scene.fills[it] == INK && scene.fillAlpha[it] == 1f }
        }
        assertEquals("neutral and not known look alike in the gearbox", inkedPieces(0), inkedPieces(null))
        assertTrue("two wheels of 20 pieces come with a gear", inkedPieces(2) == inkedPieces(null) + 40)
    }

    /** Where one drawing fades into the other, their pistons and crank pins stand in the same places (within 6 of 390 units), the counterweights nearly (13: drawn simpler there), and the same cylinder fires. */
    @Test fun thePistonsMeetInTheZoom() {
        val cylinders = Cylinders(listOf(1, 3, 4, 2))
        for (turn in 0..7) {
            val crank = turn / 4.0 + .07
            scene.lay(2.74f, pose("pulling").apply { this.crank = crank; swept = 0f; hot = 0f; load = 0f })
            val shapes = (0 until scene.count).map { scene.shape(it) }
            fun points(i: Int) = (scene.from[scene.first[i]] until scene.from[scene.first[i + 1]] step 2).map { scene.xy[it] to scene.xy[it + 1] }
            fun near(cylinder: Int, i: Int) = kotlin.math.abs(points(i).map { it.first }.average() - GasDots.CYLINDER_X[cylinder]) < 6
            for (c in 0..3) {
                val firing = cylinders.firing(crank, c)
                val where = "cylinder ${c + 1} at $crank turns"
                val piston = shapes.first { scene.fills[it] == INK && scene.fillAlpha[it] == 1f && points(it).size == 18 && near(c, it) }
                assertEquals("crown of $where", EngineMotion.crownY(firing), points(piston).minOf { it.second }, 6f)
                // the rod is the one light piece of four corners with a dark outline
                val rod = shapes.first { scene.fills[it] == inks.paper && scene.strokes[it] == INK && scene.strokeAlpha[it] > 0 && points(it).size == 4 && kotlin.math.abs(points(it).minOf { p -> p.second } - EngineMotion.pistonPinY(firing)) < 6 && points(it).minByOrNull { p -> p.second }!!.first.let { x -> kotlin.math.abs(x - GasDots.CYLINDER_X[c]) < 12 } }
                assertEquals("crank pin of $where", EngineMotion.crankPinY(firing), points(rod).maxOf { it.second }, 6f)
                val web = shapes.filter { scene.fills[it] == inks.metal && points(it).size == 4 && kotlin.math.abs(points(it).map { p -> p.first }.average() - GasDots.CYLINDER_X[c] + 19) < 2 }.flatMap(::points).map { it.second }
                val cos = EngineMotion.crankCos(firing)
                val end = EngineMotion.CRANK_Y + 32 * cos + 6 * kotlin.math.abs(EngineMotion.crankSin(firing))
                assertEquals("web's end of $where", end, if (cos > 0) web.max() else web.min(), 13f)
                val burns = shapes.any { scene.fills[it] == inks.red && scene.fillAlpha[it] > 0 && points(it).size == 18 && near(c, it) }
                assertEquals("$where burns", firing < .25f, burns)
            }
        }
    }

    /** Not knowing how hard the engine works is not the same as knowing that it hardly does. */
    @Test fun anUnknownLoadHasNoRedLine() {
        fun red(load: Float?): Int { scene.lay(1f, pose("pulling").apply { this.load = load; hot = 0f }); return (0 until scene.count).map { scene.shape(it) }.count { scene.strokes[it] == inks.red && scene.strokeAlpha[it] > .3f } }
        assertTrue(red(0f) > 0)
        assertEquals(0, red(null))
    }

    @Test fun aFrameLaysTheSameShapesAgain() {
        scene.lay(1f, pose("pulling"))
        val before = drawn().map { it.xy }
        scene.lay(2.4f, pose("changing"))
        scene.lay(1f, pose("pulling"))
        assertEquals(before, drawn().map { it.xy })
    }

    private companion object {
        const val TURN = 2 * Math.PI
        const val INK = 0xFF14181A.toInt()
        fun rgb(c: Int) = c or (0xFF shl 24)
    }
}
