package dev.cardiag.words

import dev.cardiag.recording.Recorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.Closeable
import java.io.IOException
import kotlin.concurrent.thread

/** Samples a second, one channel: what voice-to-text models take. */
const val SAMPLE_RATE = 16_000

/** Opens the phone's microphone. Throws IOException if it may not or cannot be used. */
fun interface Microphone { fun open(): Sound }

/** Sound as it arrives. [read] waits for some, and returns how many samples it put in, or less than 1 if there will be no more. */
interface Sound : Closeable { fun read(into: ShortArray): Int }

/** Whether the driver is being listened to. Words that were kept are counted by whoever keeps them ([WordKeeper]). */
data class Hearing(
    val listening: Boolean = false,
    /** How often listening has ended, so that no ending looks like the one before. */
    val endings: Int = 0,
    /** Why the last ending left no words, if it did not. */
    val problem: Problem? = null,
) {
    enum class Problem { NOTHING_HEARD, NO_MICROPHONE }
}

/** Keeps what is said about a moment: the drive being recorded, or a past one being played. */
interface WordKeeper {
    /** While false there is nothing to keep words with, and listening ends. */
    val open: Boolean
    fun keep(atMs: Long, samples: ShortArray)

    /** Waits until what was kept is on storage. */
    fun settle() = Unit
}

/**
 * Listens to what the driver says about a moment, until they have finished, and hands the sound to
 * whoever keeps it: the drive the [recorder] records, unless another is named. The microphone is open only meanwhile.
 */
class WordTaker(private val recorder: Recorder, private val microphone: Microphone) {
    private val recorded = object : WordKeeper {
        override val open get() = recorder.state.value.recording
        override fun keep(atMs: Long, samples: ShortArray) = recorder.words(atMs, samples)
        override fun settle() { recorder.settleDrive() }
    }
    private val mutableState = MutableStateFlow(Hearing())
    val state: StateFlow<Hearing> = mutableState.asStateFlow()

    /** Sound is wanted. Already false while the microphone is being closed. */
    @Volatile private var hearing = false
    /** The driver said they were done, so what was heard is kept even if it did not sound like a voice. */
    @Volatile private var byDriver = false

    /** Listens for words about the mark at [atMs], for the drive being recorded or [another]. Does nothing while already listening, or without a drive. */
    @Synchronized fun listen(atMs: Long, another: WordKeeper? = null) {
        val drive = another ?: recorded
        if (state.value.listening || !drive.open) return
        byDriver = false
        hearing = true
        mutableState.update { it.copy(listening = true, problem = null) }
        thread(name = "words") {
            val problem = take(atMs, drive)
            drive.settle() // the mark and the words are on storage before anyone is told, unless storage hangs
            mutableState.update { Hearing(endings = it.endings + 1, problem = problem) }
        }
    }

    /** The driver is done. Returns false if nobody was being listened to any more. */
    @Synchronized fun finish(): Boolean {
        if (!hearing) return false
        byDriver = true
        hearing = false
        return true
    }

    /** Ends listening for another reason: only a voice is kept. */
    fun stop() { hearing = false }

    private fun take(atMs: Long, drive: WordKeeper): Hearing.Problem? {
        val heard = ShortArray(LONGEST_S * SAMPLE_RATE)
        var length = 0
        val speech = SpeechEnd()
        try {
            microphone.open().use { sound ->
                val piece = ShortArray(SAMPLE_RATE / 50)
                while (hearing && drive.open && length < heard.size) {
                    // a microphone may hand over fewer samples than asked, and never more than fit
                    val n = minOf(sound.read(piece), piece.size, heard.size - length)
                    if (n < 1) {
                        if (length == 0) return Hearing.Problem.NO_MICROPHONE
                        break // what was heard until now still counts
                    }
                    piece.copyInto(heard, length, 0, n)
                    length += n
                    if (speech.hear(piece, n)) break
                }
                hearing = false
            }
        } catch (_: IOException) {
            return Hearing.Problem.NO_MICROPHONE
        } finally {
            hearing = false
        }
        if (length == 0 || !speech.spoken && !byDriver) return Hearing.Problem.NOTHING_HEARD
        drive.keep(atMs, heard.copyOf(length))
        return null
    }

    private companion object { const val LONGEST_S = 20 }
}
