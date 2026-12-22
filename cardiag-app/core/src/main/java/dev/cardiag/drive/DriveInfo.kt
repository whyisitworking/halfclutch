package dev.cardiag.drive

import kotlinx.serialization.Serializable

/** What is known about one drive. All times but [startedAtMs] count from its start, on a clock that never jumps. */
@Serializable
data class DriveInfo(
    val id: String,
    val startedAtMs: Long,
    val lengthMs: Long = 0,
    val ended: Boolean = false,
    val demo: Boolean = false,
    val frames: Long = 0,
    val gaps: List<Gap> = emptyList(),
    /** Lines that arrived broken and could not be kept. */
    val damagedLines: Int = 0,
    val droppedByBoard: Boolean = false,
    /** When the raw log stopped because the phone was nearly full. */
    val rawStoppedAtMs: Long? = null,
    val boardVersion: Int = 0,
    val appVersion: String = "",
    /** How the drive asked the car for what its scans found (design §3); null when it did not try. */
    val asking: AskingSummary? = null,
    /** Why the drive ended other than by its own end: "app fault" when a fault in the app stopped it; null otherwise. */
    val endedBy: String? = null,
)

/**
 * The asking during a drive: [on] is whether it was still asking (or only pausing) when last told, [stoppedWhy] why it
 * stopped for the rest of the drive ("board fault", "no replies", "off for this car"), and [perSecond] the requests sent
 * per second while it was on.
 */
@Serializable
data class AskingSummary(
    val on: Boolean,
    val stoppedWhy: String?,
    val sent: Int,
    val answered: Int,
    val missed: Int,
    val perSecond: Float,
    /** Of [answered], the replies that stopped part-way or had a gap: answers still, but a lost flow control shows here. */
    val cutShort: Int = 0,
)

/**
 * A stretch that was not recorded: "cable" (pulled out; until 2026-12-23 any end of the link), "read failed",
 * "send failed", "not answering", "stopped", "full" or "lost".
 */
@Serializable
data class Gap(val fromMs: Long, val toMs: Long, val why: String)

/** A marked moment. [by] is "you" or "app". */
@Serializable
data class Mark(val tMs: Long, val by: String, val kind: String, val text: String? = null)
