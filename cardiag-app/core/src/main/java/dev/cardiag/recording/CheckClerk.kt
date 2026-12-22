package dev.cardiag.recording

import dev.cardiag.check.CheckStore
import dev.cardiag.check.EngineCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Reads the last engine check once, and keeps each new one, on a thread of its own: the board's reader never waits for storage. */
internal class CheckClerk(store: CheckStore, now: () -> Long) {
    private val mutableLast = MutableStateFlow<EngineCheck?>(null)
    /** The last finished check, of any day; null until it has been read, or when there is none. */
    val last: StateFlow<EngineCheck?> = mutableLast.asStateFlow()

    private val clerk = ClerkThread("check clerk", "keeping an engine check", now, object : ClerkThread.Work<EngineCheck> {
        // a check finished before the file was read is newer than it
        override fun starting() { mutableLast.compareAndSet(null, store.read()) }
        override fun step(job: EngineCheck?, tMs: Long) { job?.let(store::write) }
        // it is still shown until the app closes
        override fun storageRefused() = Unit
        override fun faulted() = Unit
    })

    fun start() = clerk.start()

    fun keep(check: EngineCheck) {
        mutableLast.value = check
        clerk.put(check)
    }

    fun settle(): Boolean = clerk.settle()

    fun quit() = clerk.quit()
}
