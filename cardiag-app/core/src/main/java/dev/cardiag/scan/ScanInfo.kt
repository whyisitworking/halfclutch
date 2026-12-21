package dev.cardiag.scan

import kotlinx.serialization.Serializable

/** What is known about one scan. [car] is the key of the car it was made on ([ScanStore.carFor]). */
@Serializable
data class ScanInfo(
    val id: String,
    val car: String,
    val startedAtMs: Long,
    val engine: ScanEngine,
    val rpm: Float? = null,
    val coolant: Float? = null,
    val boardVersion: Int = 0,
    /** Null before it is done. */
    val firstCheck: FirstCheck? = null,
    val modules: List<String> = emptyList(),
    val asked: Int = 0,
    val status: ScanStatus = ScanStatus.Running,
    /** Things worth knowing about how the scan went: resumes, answers set aside, messages lost. */
    val notes: List<String> = emptyList(),
    /** The optional long sweep was started on this scan (D54): its rows follow the modules' in results.csv. */
    val longSweep: Boolean = false,
    /** The engine computer's request id the first check was sent to ("7E0"), or null for the broadcast; null in scans before D54. */
    val engineId: String? = null,
)

/**
 * Kept beside the scans of a car: the ids that name it, whether asking during drives is off, and how many drives in a
 * row ended their asking with a board fault.
 */
@Serializable
internal data class CarFile(val ids: List<Int> = emptyList(), val askingOff: Boolean = false, val faultDrives: Int = 0)
