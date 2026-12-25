package dev.cardiag.recording

import dev.cardiag.car.CarCheck
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveInfo
import dev.cardiag.drive.DriveStore
import dev.cardiag.drive.Mark
import dev.cardiag.live.Flag
import dev.cardiag.live.Instruments
import dev.cardiag.live.LineHistory
import dev.cardiag.live.LiveSnapshot
import dev.cardiag.live.LiveStats
import dev.cardiag.words.WordKeeper
import dev.cardiag.words.wav
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.Closeable
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Plays a past drive. A thread of its own reads the drive once, through everything a live car's
 * messages go through, and keeps all that the drawing needs; the messages themselves are not kept.
 * So any moment read so far can be shown at once, forwards or backwards. It has no clock: whoever
 * draws says how time passes, by [advance]. It is opened at rest, so that it is ready when [play] is pressed. All but the reading belongs to the main thread.
 */
class DrivePlayer internal constructor(
    val drive: DriveInfo, private val store: DriveStore, private val profile: CarProfile, inBackground: (read: () -> Unit) -> Unit,
) : Instruments, WordKeeper, Closeable {
    constructor(drive: DriveInfo, store: DriveStore, profile: CarProfile) : this(drive, store, profile, { read -> thread(name = "drive reader") { read() } })

    val lengthMs = drive.lengthMs.coerceAtLeast(1)
    override val redLineRpm = profile.redLineRpm
    override val firingOrder = profile.firingOrder
    override val history = LineHistory.whole(lengthMs)
    @Volatile private var stats = stats(CarCheck(profile))

    private val mutablePlaying = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = mutablePlaying.asStateFlow()
    private val mutableMarks = MutableStateFlow<List<Flag>>(emptyList())

    /** The moments the user marked in this drive. */
    val marks: StateFlow<List<Flag>> = mutableMarks.asStateFlow()

    /** How many marks and words were kept with this drive since it was opened, and how many storage refused. */
    data class Notes(val marks: Int = 0, val words: Int = 0, val wordsLost: Int = 0, val marksLost: Int = 0)

    private val mutableNotes = MutableStateFlow(Notes())
    val notes: StateFlow<Notes> = mutableNotes.asStateFlow()

    /** The moment being shown, counted from the start of the drive. */
    var positionMs = 0L
        private set

    /** The drive has been read up to here; -1 before anything has. */
    @Volatile private var readTo = -1L
    @Volatile private var closed = false
    private var clock: Long? = null
    private var held = false

    /** The moment being shown has not been read yet; time stands still until it has. */
    val waiting get() = positionMs > readTo

    init { inBackground(::read) }

    private fun stats(check: CarCheck) = LiveStats(profile, history, now = { readTo }, keepMs = lengthMs, check = check)

    private fun read() {
        try {
            val kept = store.marks(drive.id).filter { it.by == "you" }.map { Flag(it.tMs) }
            mutableMarks.update { now -> (now + kept).sortedBy { it.tMs } }
        } catch (_: IOException) {
            // the drive can be played without them
        }
        // known from the first message on, where a live car takes a second
        val stats = stats(store.check(drive.id, profile)).also { stats = it }
        store.replay(drive.id, stats, wanted = { !closed }) { readTo = it }
        readTo = Long.MAX_VALUE
    }

    override fun snapshot(): LiveSnapshot = stats.snapshot(positionMs).let { if (drive.damagedLines == 0) it else it.copy(errors = drive.damagedLines) }
    override fun flags(): List<Flag> = marks.value

    /** It is now [clockMs], on any clock that runs evenly. Returns the moment of the drive to show. */
    fun advance(clockMs: Long): Long {
        val passed = (clockMs - (clock ?: clockMs)).takeIf { it in 0..LONGEST_STEP_MS } ?: 0
        clock = clockMs
        if (playing.value && !held && !waiting) {
            positionMs = minOf(positionMs + passed, lengthMs)
            if (positionMs == lengthMs) pause()
        }
        return positionMs
    }

    /** At the end, playing starts over. */
    fun play() {
        if (closed) return
        if (positionMs == lengthMs) positionMs = 0
        mutablePlaying.value = true
    }

    fun pause() { mutablePlaying.value = false }

    /** Shows another moment, and stays on it until [letGo]. */
    fun hold(atMs: Long) {
        held = true
        positionMs = atMs.coerceIn(0, lengthMs)
    }

    /** Goes on from the moment being shown. */
    fun letGo() {
        held = false
        clock = null
    }

    /** It moves by itself: playing, and not held at a moment. */
    val moves get() = playing.value && !held

    /** Marks the moment [atMs] of the drive, for good. False when storage refuses. */
    fun mark(atMs: Long = positionMs): Boolean = try {
        store.mark(drive.id, Mark(atMs, by = "you", kind = "button"))
        mutableMarks.value = (marks.value + Flag(atMs)).sortedBy { it.tMs }
        mutableNotes.update { it.copy(marks = it.marks + 1) }
        true
    } catch (_: IOException) {
        mutableNotes.update { it.copy(marksLost = it.marksLost + 1) }
        false
    }

    override val open get() = !closed

    override fun keep(atMs: Long, samples: ShortArray) = try {
        store.saveWords(drive.id, atMs, wav(samples))
        mutableNotes.update { it.copy(words = it.words + 1) }
    } catch (_: IOException) {
        mutableNotes.update { it.copy(wordsLost = it.wordsLost + 1) }
    }

    override fun close() {
        closed = true
        pause()
    }

    private companion object {
        /** More than this between two frames means nobody was watching, so it is not played. A screen without animations is drawn once a second. */
        const val LONGEST_STEP_MS = 2_000L
    }
}
