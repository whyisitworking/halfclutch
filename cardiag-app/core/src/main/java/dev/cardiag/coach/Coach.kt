package dev.cardiag.coach

import dev.cardiag.drive.EngineRun
import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import dev.cardiag.live.RUNNING_RPM
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Speaks a phrase. [done] is called once, on any thread, when the sound ends (true) or fails (false). */
interface CoachVoice {
    fun say(text: String, done: (ok: Boolean) -> Unit)
    fun stop()

    /** It will be needed soon: whatever is slow the first time is done now, not when there is something to say. */
    fun ready() = Unit
}

/** What the coach said last on the drive under way, begun at [atMs]; [overMs] is when it had been said, or was cut, and null until then. Said silently, it is over once it could have been said. */
data class Said(val remark: Remark, val atMs: Long = remark.tMs, val overMs: Long? = null)

/** What the coach does (D73): speaks and shows its words, only shows them, or neither. */
enum class CoachMode {
    SPEAKS, SILENT, OFF;

    /** What a press of its one button makes of it. */
    fun next() = entries[(ordinal + 1) % entries.size]

    companion object {
        /** As it is stored: [on] or not, as before it could be silent, and [silent] or not. */
        fun of(on: Boolean, silent: Boolean) = if (!on) OFF else if (silent) SILENT else SPEAKS
    }
}

/**
 * What the screens show of the coach. [mode] is its one switch, for a drive under way and a past one alike (D66), and
 * [focus] the lesson being worked on, or null for everything. [lastSaid] is the last remark of the drive under way,
 * null until the first. [driving] is true while the engine turns.
 */
data class CoachState(
    val mode: CoachMode = CoachMode.OFF,
    val focus: String? = null,
    val known: Boolean? = null,
    val lastSaid: Said? = null,
    val driving: Boolean = false,
) {
    /** It watches, and its words are shown, whether or not it says them aloud. */
    val on get() = mode != CoachMode.OFF

    /** What it may speak about: everything, or only what the lesson worked on is about. */
    fun speaksOf(reason: Reason) = focus == null || reason.lesson == focus
}

/**
 * The coach on the drive under way (D65, D66): hears the car message by message ([heard], from the recorder) and the
 * phone's motion, and says what its [Watcher] finds, aloud or silently on the screen. It watches all the time the app is
 * [inFront], and speaks only while it is on, about what is being worked on, one remark at a time, and never while the driver is [listening] to the
 * microphone. A past drive is judged by a [Watcher] of its own ([DriveRemarks]) and told by [Retelling].
 *
 * Messages arrive on the board's thread and the rest from others, so everything here holds one lock, except the voice,
 * which is always called outside it.
 */
class Coach(private val voice: CoachVoice?, private val now: () -> Long) : CarListener {
    /** The trees are read with the first message or movement, not when the app is built. */
    private val watcher by lazy { Watcher(Trees.load(), speaks = { !muted() && state.value.speaksOf(it) }, say = ::say) }
    private val run = EngineRun(RUNNING_RPM)
    private var front = true
    private var listen = false
    /** Counts what was said, so that an ending that comes late is not taken for the newest one's. */
    private var phrase = 0
    private var speaking = false

    /** Calls to the voice, made after the lock is let go. */
    private val later = ArrayList<() -> Unit>()
    private val mutableState = MutableStateFlow(CoachState())
    val state: StateFlow<CoachState> = mutableState.asStateFlow()

    /** The switch, and the lesson worked on; both are kept by the owner. */
    fun settings(mode: CoachMode, focus: String?) = act {
        val begins = mode != CoachMode.OFF && !state.value.on
        if (mode == CoachMode.SPEAKS && state.value.mode != mode) voice?.let { later += it::ready }
        // turned on again, or working on something else, it starts afresh, not with what it said before
        show(state.value.copy(mode = mode, focus = focus, lastSaid = state.value.lastSaid.takeIf { !begins && focus == state.value.focus }))
        if (mode != CoachMode.SPEAKS) quiet()
    }

    /** False when the app is not in front, as when the picture-in-picture window is closed: it stops watching. */
    fun inFront(yes: Boolean) = act {
        front = yes
        if (!yes) { run.endsLeavingFront(); quiet(); show(state.value.copy(driving = false)) }
    }

    /** True while the microphone listens after a long press on Mark moment. A phrase being said is cut. */
    fun listening(yes: Boolean) = act {
        listen = yes
        if (yes) quiet()
    }

    /** One phone reading. */
    fun motion(tMs: Long, ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float) = act { if (front) watcher.motion(tMs, ax, ay, az, gx, gy, gz) }

    /** Called every 250 ms by the owner, to see the messages stop. */
    fun tick() = act { if (run.endsInSilence(now())) { quiet(); show(state.value.copy(driving = false)) } }

    /** One message from the car, on the board's thread. */
    override fun heard(tMs: Long, known: Boolean?, moment: CarMoment?) = act {
        if (!front) return@act
        run.heard(tMs)
        if (known != state.value.known) show(state.value.copy(known = known))
        if (moment == null) return@act
        if (run.starts(moment.rpm)) {
            watcher.reset()
            if (state.value.mode == CoachMode.SPEAKS) voice?.let { later += it::ready }
            show(state.value.copy(driving = true, lastSaid = null))
        }
        if (run.running) watcher.heard(tMs, known, moment)
    }

    /** Silent words are read for as long as they would have been said, so that they never come one over the other. */
    private fun muted() = voice == null || !state.value.on || listen || speaking || (state.value.lastSaid?.overMs ?: 0) > now()

    private fun say(remark: Remark) {
        val v = voice ?: return
        if (state.value.mode == CoachMode.SILENT) return show(state.value.copy(lastSaid = Said(remark, overMs = now() + remark.saysMs)))
        val mine = ++phrase
        speaking = true
        show(state.value.copy(lastSaid = Said(remark)))
        // cut before it began, it is not said at all
        later += { if (synchronized(this) { mine == phrase }) v.say(remark.text) { act { if (mine == phrase) over() } } }
    }

    /** What was being said has ended: the screen may let go of it soon (D71). */
    private fun over() {
        speaking = false
        show(state.value.run { copy(lastSaid = lastSaid?.copy(overMs = now())) })
    }

    private fun quiet() {
        if (!speaking) return
        over()
        phrase++
        voice?.let { later += it::stop }
    }

    private fun show(s: CoachState) { mutableState.value = s }

    /** Runs [block] under the lock, then calls the voice. */
    private inline fun act(block: () -> Unit) {
        val calls = synchronized(this) {
            block()
            if (later.isEmpty()) emptyList() else later.toList().also { later.clear() }
        }
        for (c in calls) c()
    }
}
