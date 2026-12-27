package dev.cardiag.coach

import dev.cardiag.drive.DriveLifecycle
import dev.cardiag.drive.EngineRun
import dev.cardiag.live.CarListener
import dev.cardiag.live.CarMoment
import dev.cardiag.live.RUNNING_RPM
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Speaks a phrase. [done] is called once, on any thread, when the sound ends (true) or fails (false). */
interface CoachVoice {
    /** With a [chime] before the words, for good news. */
    fun say(text: String, chime: Chime? = null, done: (ok: Boolean) -> Unit)
    fun stop()

    /** It will be needed soon: whatever is slow the first time is done now, not when there is something to say. */
    fun ready() = Unit
}

/** What the coach said last on the drive under way, begun at [atMs]; [overMs] is when it had been said, or was cut, and null until then. */
data class Said(val remark: Remark, val atMs: Long = remark.tMs, val overMs: Long? = null)

/** How the coach goes along (D76): talks the driver through the drive, good and bad; speaks only of a mistake that comes back; or takes notes and says nothing. */
enum class CoachMode {
    FEEDBACK, POLISH, PASSIVE;

    /** What a press of its one button makes of it. */
    fun next() = entries[(ordinal + 1) % entries.size]

    companion object {
        /** From the name it is [stored] by; before the three there was a coach that was [on], speaking or [silent], or was off. */
        fun of(stored: String?, on: Boolean?, silent: Boolean) = entries.firstOrNull { it.name == stored } ?: if (on == false || silent) PASSIVE else FEEDBACK
    }
}

/**
 * What the screens show of the coach. [mode] is its one switch, for a drive under way and a past one alike (D66), and
 * [focus] the lessons it talks about (D76). [lastSaid] is the last remark of the drive under way,
 * null until the first. [driving] is true while the engine turns. With [whys] on, it also says why a mistake matters, the first time on each drive (D80).
 */
data class CoachState(
    val mode: CoachMode = CoachMode.FEEDBACK,
    val focus: Set<String> = emptySet(),
    val known: Boolean? = null,
    val lastSaid: Said? = null,
    val driving: Boolean = false,
    val whys: Boolean = false,
) {
    /** It says something now and then. It takes notes in any case. */
    val talks get() = mode != CoachMode.PASSIVE

    /** Whether the lesson [reason] belongs to is on. */
    fun speaksOf(reason: Reason) = reason.lesson in focus

    /** Whether [remark] stands on the screen as a past drive plays: polishing, only a mistake that came back and its being put right, and after an emergency stop it always asks. */
    fun writes(remark: Remark) = speaksOf(remark.reason) && (mode != CoachMode.POLISH || remark.again || remark.reason == Reason.HARDSTOP)

    /** Whether it is said aloud, live or as a past drive plays. */
    fun tells(remark: Remark) = talks && writes(remark)
}

/**
 * The coach on the drive under way (D65, D66): hears the car message by message ([heard], from the recorder) and the
 * phone's motion, marks everything the driver does with a dot, and says what its [Watcher] finds. It watches all the time the app is
 * [inFront], and speaks as its mode says, about the lessons that are on, one remark at a time, and never while the driver is [listening] to the
 * microphone. A past drive is judged by a [Watcher] of its own ([DriveRemarks]) and told by [Retelling].
 *
 * Messages arrive on the board's thread and the rest from others, so everything here holds one lock, except the voice,
 * which is always called outside it.
 */
class Coach(private val voice: CoachVoice?, private val now: () -> Long) : CarListener {
    /** The trees are read with the first message or movement, not when the app is built. */
    private val watcher by lazy { Watcher(Trees.load(), speaks = { !muted() && state.value.speaksOf(it) }, mark = ::mark, explains = { state.value.whys }, say = ::say) }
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

    /** Never changed, only replaced, so that drawing need not wait for the lock. */
    @Volatile private var marked = emptyList<Dot>()

    /** What was done in the last minute and a half, as it went, the oldest first (D76). None while it only takes notes: nobody should drive for the dots. */
    val dots: List<Dot> get() = if (state.value.talks) marked else emptyList()

    /** The mode, the lessons it talks about, and whether it says why; all are kept by the owner. */
    fun settings(mode: CoachMode, focus: Set<String>, whys: Boolean = false) = act {
        val was = state.value
        val talks = mode != CoachMode.PASSIVE
        if (talks && !(was.talks && ready)) { ready = true; voice?.let { later += it::ready } }
        // talking again, or about something else, it starts afresh, not with what it said before
        show(was.copy(mode = mode, focus = focus, whys = whys, lastSaid = was.lastSaid.takeIf { was.talks && focus == was.focus }))
        if (!talks) quiet()
    }

    private var ready = false

    /** The next engine heard is another drive's. */
    private var another = true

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
        // a cable that shook loose does not make it another drive, as it does not for the recorder
        if (tMs - run.lastHeardMs !in 0..DriveLifecycle.PATIENCE_MS) another = true
        run.heard(tMs)
        if (known != state.value.known) show(state.value.copy(known = known))
        if (moment == null) return@act
        if (run.starts(moment.rpm)) {
            if (another) { watcher.begin(); marked = emptyList() }
            another = false
            if (state.value.talks) voice?.let { later += it::ready }
            show(state.value.copy(driving = true, lastSaid = null))
        }
        if (run.running) watcher.heard(tMs, known, moment)
    }

    private fun muted() = voice == null || listen || speaking

    private fun mark(dot: Dot) { marked = marked.filter { it.tMs != dot.tMs && dot.tMs - it.tMs < KEPT_MS } + dot }

    /** False for what is only noted. */
    private fun say(remark: Remark): Boolean {
        val v = voice ?: return false
        if (!state.value.tells(remark)) return false
        val mine = ++phrase
        speaking = true
        show(state.value.copy(lastSaid = Said(remark)))
        // cut before it began, it is not said at all
        later += { if (synchronized(this) { mine == phrase }) v.say(remark.text, remark.chime) { act { if (mine == phrase) over() } } }
        return true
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

    private companion object { const val KEPT_MS = 90_000L }
}
