package dev.cardiag.stage

import dev.cardiag.asking.Request
import dev.cardiag.board.SimEngine
import dev.cardiag.board.TimedLine

/**
 * A pretend car that answers a scan, for looking at the Scan screen on the stage: the engine computer at [engine] and
 * one more module at [other] answer `01 00` and a handful of Mode 21 blocks, some of them long, and refuse the rest,
 * Mode 22 included, so the scan ends within minutes. Asked of every module at once (the first check of a car the app
 * does not know), the engine computer answers. About problems and its road speed the engine says what [about] does.
 * Everything else stays silent.
 */
internal class PretendCar(private val engine: Int, private val other: Int, private val about: SimEngine = SimEngine()) : (Request) -> List<TimedLine> {
    override fun invoke(request: Request): List<TimedLine> {
        val from = if (request.to == FUNCTIONAL) engine else request.to
        if (from != engine && from != other) return emptyList()
        val p = request.payload.map { it.toInt() and 0xFF }
        val asked = if (from == engine) about.reply(p) else null
        val reply = when {
            asked != null -> asked.ifEmpty { return emptyList() }
            p[0] == 0x01 && p.getOrNull(1) == 0x00 -> listOf(0x41, 0x00, 0x80, 0x08, 0x00, 0x00) // 01 and 0D
            p[0] == 0x21 && p.getOrNull(1) in BLOCKS -> listOf(0x61, p[1]) + List(6 + p[1] * 9) { (it * 37 + p[1]) and 0xFF }
            else -> listOf(0x7F, p[0], if (p[0] == 0x22) 0x11 else 0x12)
        }
        return frames(from + 8, reply)
    }

    private fun frames(id: Int, bytes: List<Int>): List<TimedLine> {
        val chunks = if (bytes.size <= 7) listOf(listOf(bytes.size) + bytes)
        else listOf(listOf(0x10 or (bytes.size shr 8), bytes.size and 0xFF) + bytes.take(6)) +
            bytes.drop(6).chunked(7).mapIndexed { i, c -> listOf(0x20 or ((i + 1) and 0x0F)) + c }
        return chunks.mapIndexed { i, c ->
            TimedLine(8L + i, "t%03X8".format(id) + (c + List(8 - c.size) { 0 }).joinToString("") { "%02X".format(it) })
        }
    }

    private companion object {
        val BLOCKS = setOf(0x01, 0x02, 0x03, 0x05, 0x07)
        /** The OBD id that asks every module at once. */
        const val FUNCTIONAL = 0x7DF
    }
}
