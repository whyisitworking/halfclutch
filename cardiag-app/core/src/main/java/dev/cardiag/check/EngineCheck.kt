package dev.cardiag.check

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** How sure the car is of a problem. */
@Serializable
enum class Sureness {
    /** The car has confirmed it. */
    STORED,
    /** Noticed, and not confirmed: no warning light. */
    PENDING,
}

/** One problem the engine keeps, e.g. P0401. [name] is null when its meaning is not known, never a guess. */
@Serializable
data class Problem(val code: String, val name: String?, val sureness: Sureness, val permanent: Boolean = false)

/**
 * What the engine answered when asked about problems (D63, D64). Only the engine is asked, so nothing here says that
 * the rest of the car is fine. [atMs] is the phone's wall clock. [light] is the engine's warning light, null if it
 * did not say. [complete]: every question was answered in full, or refused for good, and the engine counts
 * as many stored codes as it listed; when false there may be more problems than these. No problems is always complete. A check kept before this was
 * told reads as not complete.
 */
@Serializable
data class EngineCheck(val atMs: Long, val problems: List<Problem>, val light: Boolean? = null, val complete: Boolean = false) {
    val stored get() = problems.filter { it.sureness == Sureness.STORED }
    val pending get() = problems.filter { it.sureness == Sureness.PENDING }
}

/** Where the check of the car plugged in now stands. */
sealed interface CheckState {
    /** Not asked yet: no car, or not known to be parked. */
    data object Waiting : CheckState
    data object Checking : CheckState
    data class Done(val check: EngineCheck) : CheckState
    /** Asked, and the engine did not answer in full. It says nothing about problems. */
    data object NoAnswer : CheckState
}

/** All the screens need to know about the engine check. */
interface CheckSource {
    val check: StateFlow<CheckState>
    /** The last finished check kept on the phone, of any day; null if there is none. */
    val lastCheck: StateFlow<EngineCheck?>
}
