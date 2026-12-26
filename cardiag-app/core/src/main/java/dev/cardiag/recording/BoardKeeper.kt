package dev.cardiag.recording

import dev.cardiag.board.BoardPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach

/** The phone's USB, as far as boards are concerned. */
interface UsbDoor {
    /** The name Android gave the plugged-in board, or null. A board plugged in again gets a new one. */
    fun device(): String?
    fun allowed(device: String): Boolean
    fun ask(device: String)

    /** Slow: not for the main thread. Throws IOException. */
    fun open(device: String): BoardPort
}

/** Whoever reads the board once it is open. */
interface BoardUser {
    val state: StateFlow<RecorderState>
    fun attach(demo: Boolean = false, open: () -> BoardPort)
    fun detach()

    /** Shows why there is no board to read. */
    fun explain(link: Link)
}

/**
 * Decides when the board is opened and let go. The rule: it is open while someone is looking, a drive is being recorded
 * or waited for ([waiting]) or a scan [watch]ed runs, and never twice. A board plugged in during a sample takes its place. If
 * it stops answering but is still plugged in, it is opened again. Main thread only; call [check] whenever anything changes.
 */
class BoardKeeper(
    private val usb: UsbDoor,
    private val user: BoardUser,
    private val later: (Long, () -> Unit) -> Unit,
) {
    private var looking = false
    /** The newest [ScanState.running] seen by [watch]. */
    private var scanning = false
    /** The device that was handed to the user. */
    private var current: String? = null
    private val waits = MutableStateFlow(false)
    /** Goes up each time the car falls quiet or is heard again, so that only the newest quiet can become too long. */
    private var quiets = 0
    private var quiet = false

    /**
     * A drive to come records itself (D71), so the car is listened to with the phone in a pocket too. It begins once the
     * car has been heard, and lasts through a link that drops and an ignition that is off for a while, until the board is
     * unplugged or the car has been quiet for [LONGEST_QUIET_MS]: a phone left in a parked car is not kept awake all night.
     */
    val waiting: StateFlow<Boolean> = waits.asStateFlow()

    private var tries = 0
    private var retrying = false

    fun inFront(yes: Boolean) {
        looking = yes
        check()
    }

    /** The user wants Android's question. It is never asked unbidden: Android asks by itself when a board is plugged in. */
    fun ask() {
        usb.device()?.let { if (usb.allowed(it)) check() else usb.ask(it) }
    }

    /**
     * Checks on every change of the user's state, and whenever a scan of [scans] starts or stops, which is the one
     * thing that says whether a scan runs; on the main thread, until cancelled.
     */
    suspend fun watch(scans: Flow<ScanState>) {
        merge(user.state, scans.map { it.running }.distinctUntilChanged().onEach { scanning = it }).collect { check() }
    }

    fun check() {
        val state = user.state.value
        waitForDrives(state)
        val device = if (looking || state.recording || waits.value || scanning) usb.device() else null
        if (state.demo) {
            // the car wins over a sample, unless the sample is being recorded or this very board led to it
            if (!state.recording && device != null && device != current && usb.allowed(device)) open(device)
            return
        }
        if (state.link == Link.LISTENING) tries = 0
        if (current != null && current != device) {
            current = null
            tries = 0
            user.detach()
        }
        when {
            device == null -> if (user.state.value.link == Link.NEEDS_PERMISSION) user.explain(Link.NONE)
            !usb.allowed(device) -> if (user.state.value.link != Link.NEEDS_PERMISSION) user.explain(Link.NEEDS_PERMISSION)
            current == null -> open(device)
            user.state.value.link == Link.NONE -> retry(device)
        }
    }

    private fun waitForDrives(state: RecorderState) {
        val heard = state.link == Link.LISTENING && !state.demo
        if (!state.auto || state.demo || state.strange || usb.device() == null) waits.value = false else if (heard) waits.value = true
        if (quiet == (waits.value && !heard)) return
        quiet = !quiet
        val newest = ++quiets
        if (quiet) later(LONGEST_QUIET_MS) {
            if (newest == quiets) {
                waits.value = false
                check()
            }
        }
    }

    private fun open(device: String) {
        current = device
        user.attach { usb.open(device) }
    }

    private fun retry(device: String) {
        if (retrying) return
        retrying = true
        later((FIRST_WAIT_MS shl tries.coerceAtMost(4)).coerceAtMost(LONGEST_WAIT_MS)) {
            retrying = false
            if (current == device && user.state.value.link == Link.NONE) {
                tries++
                current = null
                check()
            }
        }
    }

    private companion object {
        const val FIRST_WAIT_MS = 500L
        const val LONGEST_WAIT_MS = 5_000L
        const val LONGEST_QUIET_MS = 3_600_000L
    }
}
