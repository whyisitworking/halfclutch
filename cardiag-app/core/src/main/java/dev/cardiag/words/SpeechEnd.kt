package dev.cardiag.words

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10

/**
 * Decides from the sound alone whether someone has spoken and has finished. A cabin is loud but
 * steady, and speech comes and goes: so a voice is whatever stands clearly above the quietest
 * moment of the last few seconds, for longer than a knock does. Most road noise is below speech
 * and is filtered away first.
 */
internal class SpeechEnd {
    /** Someone has spoken. */
    var spoken = false
        private set

    private val rumble = Array(2) { HighPass() }
    private var energy = 0.0
    private var inBlock = 0
    private var block = 0
    private var lastVoice = 0
    private var started = false
    private val levels = DoubleArray(FLOOR_BLOCKS) { Double.MAX_VALUE }
    private val voiced = BooleanArray(RECENT_BLOCKS)

    /** Takes the next [count] samples. Returns true once there is nothing more to wait for. */
    fun hear(samples: ShortArray, count: Int): Boolean {
        for (i in 0 until count) {
            var s = samples[i].toDouble()
            for (filter in rumble) s = filter.pass(s)
            energy += s * s
            if (++inBlock == BLOCK) endBlock()
        }
        return block - lastVoice >= if (spoken) QUIET_BLOCKS else NOTHING_BLOCKS
    }

    private fun endBlock() {
        val level = 10 * log10(energy / BLOCK + 1)
        energy = 0.0
        inBlock = 0
        if (level > NOTHING_DB) started = true
        // some phones give pure silence at first, which is not how quiet the cabin is
        if (started) levels[block % FLOOR_BLOCKS] = level
        val voice = level > levels.min() + ABOVE_FLOOR_DB && level > FAINT_DB
        voiced[block % RECENT_BLOCKS] = voice
        block++
        // once someone speaks, less is enough: a pause for thought must not end it
        if (voice && voiced.count { it } >= if (spoken) MORE_VOICE_BLOCKS else VOICE_BLOCKS) {
            spoken = true
            lastVoice = block
        }
    }

    /** Lets through what is above 300 Hz. */
    private class HighPass {
        private var before = 0.0
        private var out = 0.0
        fun pass(s: Double): Double {
            out = KEEP * (out + s - before)
            before = s
            return out
        }
    }

    private companion object {
        val KEEP = exp(-2 * PI * 300 / SAMPLE_RATE)
        /** A twentieth of a second, short enough to fall between two syllables. Everything below counts in these. */
        const val BLOCK = SAMPLE_RATE / 20
        const val FLOOR_BLOCKS = 80
        const val RECENT_BLOCKS = 20
        const val VOICE_BLOCKS = 5
        const val MORE_VOICE_BLOCKS = 2
        const val QUIET_BLOCKS = 40
        const val NOTHING_BLOCKS = 120
        /** Low on purpose: keeping a few seconds of road costs less than losing what was said. */
        const val ABOVE_FLOOR_DB = 5.0
        const val NOTHING_DB = 1.0
        /** Below this even a perfectly silent room holds no voice. */
        const val FAINT_DB = 20.0
    }
}
