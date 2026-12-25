package dev.cardiag.app

import dev.cardiag.coach.LessonBook
import dev.cardiag.files.Canlog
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

    /** The stage's drive: cut from a real one where it ends as it begins, so it can play round and round. */
    @Test fun theStagesDriveIsRealAndLoops() {
        val lines = GZIPInputStream(File("src/stage/assets/drive.canlog").inputStream()).use { Canlog.read(it) }
        assertTrue(lines.size > 70_000 && lines.last().tMs in 70_000L..80_000L)
        fun rpm(text: String) = (text.substring(9, 11).toInt(16) or (text.substring(11, 13).toInt(16) shl 8)) / 4f
        val rpms = lines.filter { it.text.startsWith("t316") }.map { rpm(it.text) }
        assertTrue(abs(rpms.first() - rpms.last()) < 50)
        assertTrue("${rpms.max()}", rpms.max() > 3_400)
    }

    /** Each lesson's example moment is an asset that reads as a canlog and holds no diagnostic replies. */
    @Test fun lessonExamplesRead() {
        val examples = LessonBook.load().lessons.mapNotNull { it.example }
        assertTrue(examples.isNotEmpty())
        for (example in examples) {
            val lines = GZIPInputStream(File(assets, example.asset).inputStream()).use { Canlog.read(it) }
            assertTrue(example.asset, lines.size > 1_000 && lines.first().tMs < 100 && lines.last().tMs in 14_000L..16_000L)
            assertTrue(example.asset, lines.none { it.text.startsWith("t7") })
        }
    }

    /** The coach's voice is not kept in git: tools/phonon.sh makes it. */
    @Test fun phononAssetsArePresent() {
        val phonon = File("phonon")
        val wanted = listOf("config.json", "model.safetensors", "tokenizer.json", "voices/0zLApsZfVLLNaEGl.safetensors")
        val missing = wanted.filter { !File(phonon, "model/$it").isFile }
        assertEquals("Run tools/phonon.sh in cardiag-app to make app/phonon/", emptyList<String>(), missing)
        val source = File(phonon, "SOURCE.txt")
        assertTrue("Run tools/phonon.sh in cardiag-app to make app/phonon/", source.isFile && "18b05be638aeee7b1bcedc3a0db263a91276cdd8" in source.readText())
        assertTrue("Run tools/phonon.sh in cardiag-app to make libptts_ffi.so", File("src/main/jniLibs/arm64-v8a/libptts_ffi.so").isFile)
    }
}
