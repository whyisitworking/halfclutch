package dev.cardiag.words

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioSystem

class WavTest {
    /** Read back by Java's own reader, not ours. */
    @Test fun othersCanReadIt() {
        AudioSystem.getAudioInputStream(ByteArrayInputStream(wav(shortArrayOf(1, -2, 32_767, -32_768)))).use {
            assertEquals(16_000f, it.format.sampleRate)
            assertEquals(listOf(1, 16), listOf(it.format.channels, it.format.sampleSizeInBits))
            assertEquals(4, it.frameLength)
            assertArrayEquals(byteArrayOf(1, 0, -2, -1, -1, 127, 0, -128), it.readBytes())
        }
    }
}
