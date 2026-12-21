package dev.cardiag.scan

import kotlinx.serialization.Serializable

/** What is known about one scan. [car] is the fingerprint of the car it was made on. */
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
    /** "passed" or "failed: <why>"; null before it is done. */
    val firstCheck: String? = null,
    val modules: List<String> = emptyList(),
    val asked: Int = 0,
    /** "running", "paused: <why>" or "done". */
    val status: String = "running",
)

/** Kept beside the scans of a car: the ids that name it, and whether asking is off. */
@Serializable
internal data class CarFile(val ids: List<Int> = emptyList(), val askingOff: Boolean = false)
