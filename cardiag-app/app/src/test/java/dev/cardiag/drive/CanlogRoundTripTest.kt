package dev.cardiag.drive

import dev.cardiag.board.readCanlog
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.GZIPInputStream

/** Runs the project's own tools/canlog.py on a drive this app wrote. */
class CanlogRoundTripTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun canlogReplaysADrive() {
        val tool = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "tools/canlog.py") }.firstOrNull { it.exists() }
        assumeTrue(tool != null)
        val store = DriveStore(folder.root, "0.1") { Long.MAX_VALUE }
        val writer = store.create(1_797_616_209_055, 1011, demo = false)
        val capture = javaClass.getResourceAsStream("/engine-off.log")!!.use { readCanlog(it) }
        for (l in capture) { writer.frame(l.tMs, l.text.toByteArray(), l.text.length); writer.tick(l.tMs) }
        writer.close()
        val plain = File(folder.root, "drive.log")
        GZIPInputStream(File(folder.root, "${writer.id}/raw-0.log.gz").inputStream()).use { i -> plain.outputStream().use { i.copyTo(it) } }
        val run = ProcessBuilder("python3", tool!!.path, "replay", "--quiet", plain.path).redirectErrorStream(true).start()
        val said = run.inputStream.reader().readText()
        assertEquals(said, 0, run.waitFor())
        assertEquals("16091 frames, 17 distinct ids", said.lines().first())
    }
}
