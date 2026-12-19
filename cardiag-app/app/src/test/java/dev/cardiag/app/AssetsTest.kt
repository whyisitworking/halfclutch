package dev.cardiag.app

import dev.cardiag.board.readCanlog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.math.abs

class AssetsTest {
    private val assets = File("src/main/assets")

    /** The build tools unpack assets named .gz and drop the ending, so the app would not find them. */
    @Test fun noAssetEndsInGz() = assertEquals(emptyList<String>(), assets.list()!!.filter { it.endsWith(".gz") })

    /** Cut from a real drive where it ends as it begins, so it can play round and round. */
    @Test fun theSampleDriveIsRealAndLoops() {
        val lines = GZIPInputStream(File(assets, SAMPLE_DRIVE).inputStream()).use { readCanlog(it) }
        assertTrue(lines.size > 70_000 && lines.last().tMs in 70_000L..80_000L)
        fun rpm(text: String) = (text.substring(9, 11).toInt(16) or (text.substring(11, 13).toInt(16) shl 8)) / 4f
        val rpms = lines.filter { it.text.startsWith("t316") }.map { rpm(it.text) }
        assertTrue(abs(rpms.first() - rpms.last()) < 50)
        assertTrue("${rpms.max()}", rpms.max() > 3_400)
    }
}
