package dev.cardiag.app

import dev.cardiag.board.readCanlog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

class AssetsTest {
    private val assets = File("src/main/assets")

    /** The build tools unpack assets named .gz and drop the ending, so the app would not find them. */
    @Test fun noAssetEndsInGz() = assertEquals(emptyList<String>(), assets.list()!!.filter { it.endsWith(".gz") })

    @Test fun demoTrafficIsWhole() =
        assertEquals(16_091, GZIPInputStream(File(assets, DEMO_TRAFFIC).inputStream()).use { readCanlog(it) }.size)
}
