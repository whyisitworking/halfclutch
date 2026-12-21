package dev.cardiag.coach

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reads a text aloud while parked, one sentence at a time, each after the last has finished. A
 * sentence that fails ends the reading. [reading] is true until the text is done, stopped or failed.
 * The voice calls back on its own thread, so every step holds [lock]; [generation] tells a late
 * callback from an old reading apart from the current one.
 */
class Reader(private val voice: CoachVoice?) {
    private val lock = Any()
    private var generation = 0
    private val _reading = MutableStateFlow(false)
    val reading: StateFlow<Boolean> = _reading.asStateFlow()

    /** Reads [text], first stopping any reading in progress. */
    fun read(text: String) {
        val voice = voice ?: return
        val sentences = text.split(Regex("(?<=[.?!])\\s+")).filter { it.isNotBlank() }
        synchronized(lock) {
            if (_reading.value) voice.stop()
            generation++
            _reading.value = sentences.isNotEmpty()
            if (sentences.isNotEmpty()) sayFrom(voice, sentences, 0, generation)
        }
    }

    fun stop() {
        synchronized(lock) {
            if (!_reading.value) return
            generation++
            _reading.value = false
            voice?.stop()
        }
    }

    private fun sayFrom(voice: CoachVoice, sentences: List<String>, at: Int, mine: Int) {
        synchronized(lock) {
            if (mine != generation) return
            if (at == sentences.size) {
                _reading.value = false
                return
            }
            voice.say(sentences[at]) { ok ->
                if (ok) {
                    sayFrom(voice, sentences, at + 1, mine)
                } else {
                    synchronized(lock) { if (mine == generation) _reading.value = false }
                }
            }
        }
    }
}

/** How long [text] takes to read aloud at 2.5 words a second, to the nearest 10 s: "About 1 min 30 s". */
fun spokenLength(text: String): String {
    val words = text.split(Regex("\\s+")).count { it.isNotEmpty() }
    val seconds = Math.round(words / 2.5 / 10).toInt() * 10
    val min = seconds / 60
    val s = seconds % 60
    return when {
        min == 0 -> "About $s s"
        s == 0 -> "About $min min"
        else -> "About $min min $s s"
    }
}
