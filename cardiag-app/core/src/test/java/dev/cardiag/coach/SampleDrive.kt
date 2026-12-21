package dev.cardiag.coach

import dev.cardiag.board.BoardListener
import dev.cardiag.board.SlcanParser
import java.io.File
import java.util.zip.GZIPInputStream

/** The real drives in samples/, read from the core module's folder. Never written. */
object SampleDrive {
    private val root = File("../../samples/drives")

    fun ids(): List<String> = root.listFiles { f -> File(f, "raw-0.log.gz").exists() }!!.map { it.name }.sorted()

    /** Feeds the drive's messages to [into] and its motion rows to [motion], in time order. [clock] is set before each. */
    fun play(id: String, into: BoardListener, motion: Motion?, clock: (Long) -> Unit) =
        play(id, into, { t, ax, ay, az, gx, gy, gz -> motion?.hear(t, ax, ay, az, gx, gy, gz) }, clock)

    /** As above, giving each motion row (time, then acceleration and spin) to [motion]. */
    fun play(id: String, into: BoardListener, motion: (Long, Float, Float, Float, Float, Float, Float) -> Unit, clock: (Long) -> Unit) {
        val rows = File(root, "$id/motion.csv").takeIf { it.exists() }?.readLines()?.drop(1)?.map { it.split(",") }
            // a row may lack some readings (one early row has no acceleration); it is left out
            ?.filter { it.size >= 7 && (0..6).all { i -> it[i].isNotEmpty() } } ?: emptyList()
        var next = 0
        val parser = SlcanParser(into)
        GZIPInputStream(File(root, "$id/raw-0.log.gz").inputStream()).bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.startsWith("#") || line.isBlank()) continue
                val space = line.indexOf(' ')
                val ms = line.substring(0, space).toLong()
                while (next < rows.size && rows[next][0].toLong() <= ms) {
                    val r = rows[next++]
                    clock(r[0].toLong())
                    motion(r[0].toLong(), r[1].toFloat(), r[2].toFloat(), r[3].toFloat(), r[4].toFloat(), r[5].toFloat(), r[6].toFloat())
                }
                clock(ms)
                val bytes = (line.substring(space + 1) + "\r").toByteArray()
                parser.feed(bytes, bytes.size)
            }
        }
    }
}
