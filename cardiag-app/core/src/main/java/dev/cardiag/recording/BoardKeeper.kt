package dev.cardiag.recording

import dev.cardiag.board.BoardPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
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
 * Decides when the board is opened and let go. The rule: it is open while someone is looking, a
 * drive is being recorded or a scan [watch]ed runs, and never twice. A board plugged in during a sample takes its place. If it stops answering but is still
 * plugged in, it is opened again. Main thread only; call [check] whenever anything changes.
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
        val device = if (looking || state.recording || scanning) usb.device() else null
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
    }
}
