package dev.cardiag.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import android.system.Os
import android.util.Log
import dev.cardiag.coach.Chime
import dev.cardiag.coach.CoachVoice
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * The coach's voice: Phonon 31M, on the phone's CPU. The model ships in the APK under `model/`; on
 * first use it is copied to the app's files, loaded once, and kept. Everything runs on one thread of
 * its own, one phrase after another. [voiceFile] is the voice's file in `model/voices/`.
 */
class PhononVoice(private val context: Context, voiceFile: String) : CoachVoice {
    private val voiceName = voiceFile.removeSuffix(".safetensors")
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "coach voice") }
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()

    // Made and used on the worker thread; [stop] also cuts the speaker from outside
    private var tts: PhononTTS? = null
    @Volatile private var track: AudioTrack? = null

    @Volatile private var failed = false
    /** Each phrase gets the next number; [stop] cuts every phrase up to the newest. */
    private val issued = AtomicLong()
    private val stoppedThrough = AtomicLong()

    /** Loads the model now, so that the first phrase does not wait for it. */
    override fun ready() {
        if (!failed) worker.execute { load() }
    }

    override fun say(text: String, chime: Chime?, done: (ok: Boolean) -> Unit) {
        if (failed) return done(false)
        val mine = issued.incrementAndGet()
        worker.execute {
            val ok = try {
                speak(text, chime) { mine <= stoppedThrough.get() }
            } catch (t: Throwable) {
                Log.w(TAG, "speaking failed", t)
                false
            }
            done(ok)
        }
    }

    override fun stop() {
        stoppedThrough.set(issued.get())
        // Cut what is already in the speaker. The worker writes without blocking, so it sees the stop.
        track?.let { runCatching { it.pause(); it.flush() } }
    }

    /** True if the whole phrase was played. */
    private fun speak(text: String, chime: Chime?, stopped: () -> Boolean): Boolean {
        if (stopped()) return false
        val tts = load() ?: return false
        val track = track ?: return false
        // a phone call or another app that will not share the speaker: say nothing
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        try {
            track.pause(); track.flush()
            // Some phones keep counting the head across a flush, so measure from here
            val start = track.playbackHeadPosition
            track.play()
            var written = 0
            fun play(pcm: FloatArray): Boolean {
                // A blocking write could wait for ever on a speaker that stop() paused
                var at = 0
                while (at < pcm.size && !stopped()) {
                    val n = track.write(pcm, at, pcm.size - at, AudioTrack.WRITE_NON_BLOCKING)
                    if (n < 0) return false
                    at += n
                    if (at < pcm.size) Thread.sleep(10)
                }
                written += at
                return !stopped()
            }
            if (chime != null && !play(chime.notes(RATE))) return false
            tts.speak(text, ::play)
            // The last pieces are still in the speaker: wait for them, or for a stop
            val giveUpAt = SystemClock.elapsedRealtime() + written * 1_000L / RATE + 1_000
            while (!stopped() && track.playbackHeadPosition - start < written && SystemClock.elapsedRealtime() < giveUpAt) Thread.sleep(20)
            return !stopped()
        } finally {
            // Also on a failure, so nothing goes on playing after done(false)
            runCatching { track.pause(); track.flush() }
            audio.abandonAudioFocusRequest(focus)
        }
    }

    /** The model, loaded the first time. Null, and [failed], if it cannot be. */
    private fun load(): PhononTTS? {
        tts?.let { return it }
        if (failed) return null
        return try {
            val dir = File(context.filesDir, "phonon")
            fresh(dir)
            copy("model", dir)
            // One thread per core is too many on phones that mix fast and slow cores (xn-ptts/android/README.md)
            Os.setenv("RAYON_NUM_THREADS", "2", true)
            val loaded = PhononTTS(dir.path, "en")
            loaded.setVoice(voiceName)
            track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            tts = loaded
            loaded
        } catch (t: Throwable) {
            Log.w(TAG, "Phonon did not load", t)
            failed = true
            null
        }
    }

    /**
     * Empties [dir] when the shipped SOURCE.txt (the commit and every file's sha256) is not the one copied last
     * time, so a new model of the same size is not missed. The copy that follows then fills it.
     */
    private fun fresh(dir: File) {
        val shipped = context.assets.open(SOURCE).use { it.readBytes() }
        val kept = File(dir, SOURCE)
        if (kept.exists() && kept.readBytes().contentEquals(shipped)) return
        dir.deleteRecursively()
        dir.mkdirs()
        kept.writeBytes(shipped)
    }

    /** Copies the asset folder [from] to [to], each file only if its size differs. */
    private fun copy(from: String, to: File) {
        val assets = context.assets
        for (name in assets.list(from).orEmpty()) {
            val path = "$from/$name"
            val file = File(to, name)
            if (assets.list(path).orEmpty().isNotEmpty()) {
                copy(path, file)
                continue
            }
            val size = assets.openFd(path).use { it.length }
            if (file.length() == size) continue
            file.parentFile?.mkdirs()
            assets.open(path).use { input -> file.outputStream().use { input.copyTo(it) } }
        }
    }

    private companion object {
        const val TAG = "PhononVoice"
        const val RATE = 24_000
        const val SOURCE = "SOURCE.txt"
    }
}
