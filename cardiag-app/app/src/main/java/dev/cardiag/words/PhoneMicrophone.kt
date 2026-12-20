package dev.cardiag.words

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.util.Log
import java.io.IOException

/**
 * The phone's own microphone. Two beeps say "speak now" and one says it is over, so nobody has to
 * look; whatever else the phone was playing waits meanwhile.
 */
class PhoneMicrophone(context: Context) : Microphone {
    private val audio = context.getSystemService(AudioManager::class.java)

    override fun open(): Sound {
        val record = newRecord()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .build()
        audio.requestAudioFocus(focus)
        beep(ToneGenerator.TONE_PROP_BEEP2)
        val listening = Listening(record, focus)
        record.startRecording() // which says nothing when it fails
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            listening.close()
            throw IOException("the microphone would not start")
        }
        return listening
    }

    // without the permission the recorder is built but never ready, or refuses: both are handled
    @SuppressLint("MissingPermission")
    private fun newRecord(): AudioRecord {
        val least = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = try {
            // this source leaves the voice as it is, which voice to text prefers
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(least, SAMPLE_RATE))
        } catch (e: RuntimeException) {
            throw IOException("no microphone", e)
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IOException("the microphone may not be used")
        }
        return record
    }

    private inner class Listening(private val record: AudioRecord, private val focus: AudioFocusRequest) : Sound {
        override fun read(into: ShortArray): Int = record.read(into, 0, into.size)

        override fun close() {
            record.release()
            beep(ToneGenerator.TONE_PROP_BEEP)
            audio.abandonAudioFocusRequest(focus)
        }
    }

    /** Beeps, and returns when it is over. */
    private fun beep(tone: Int) {
        try {
            val tones = ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME)
            tones.startTone(tone)
            Thread.sleep(BEEP_MS)
            tones.release()
        } catch (e: RuntimeException) {
            Log.w("PhoneMicrophone", "no beep", e) // Android has no player to spare; the words matter more
        }
    }

    private companion object {
        const val VOLUME = 70
        const val BEEP_MS = 350L
    }
}
