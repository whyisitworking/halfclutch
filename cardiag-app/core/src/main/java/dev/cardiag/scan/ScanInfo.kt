package dev.cardiag.scan

import kotlinx.serialization.Serializable

/** What is known about one scan. [car] is the key of the car it was made on ([ScanStore.carFor]). */
@Serializable
data class ScanInfo(
    val id: String,
    val car: String,
    val startedAtMs: Long,
    /** "off" or "running". */
    val engine: String,
    val rpm: Float? = null,
    val coolant: Float? = null,
    val boardVersion: Int = 0,
    /** "passed", "failed: <why>", or "not needed" (an earlier scan of the car passed it); null before it is done. */
    val firstCheck: String? = null,
    val modules: List<String> = emptyList(),
    val asked: Int = 0,
    /** "running", "paused: <why>" or "done". */
    val status: String = "running",
    /** Things worth knowing about how the scan went: resumes, answers set aside, messages lost. */
    val notes: List<String> = emptyList(),
)

/**
 * Kept beside the scans of a car: the ids that name it, whether asking during drives is off, and how many drives in a
 * row ended their asking with a board fault.
 */
@Serializable
internal data class CarFile(val ids: List<Int> = emptyList(), val askingOff: Boolean = false, val faultDrives: Int = 0)
