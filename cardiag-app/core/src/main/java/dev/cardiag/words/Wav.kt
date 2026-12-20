package dev.cardiag.words

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The samples as the bytes of a WAV file. */
internal fun wav(samples: ShortArray): ByteArray {
    val size = samples.size * 2
    val out = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
    out.put("RIFF".toByteArray()).putInt(36 + size).put("WAVE".toByteArray())
    // plain samples, one channel, then bytes a second, bytes a sample and bits a sample
    out.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort(2).putShort(16)
    out.put("data".toByteArray()).putInt(size)
    out.asShortBuffer().put(samples)
    return out.array()
}
