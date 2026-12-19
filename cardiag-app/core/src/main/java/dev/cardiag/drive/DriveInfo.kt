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
)

/** A stretch that was not recorded: "cable", "stopped", "full" or "lost". */
@Serializable
data class Gap(val fromMs: Long, val toMs: Long, val why: String)

/** A marked moment. [by] is "you" or "app". */
@Serializable
data class Mark(val tMs: Long, val by: String, val kind: String, val text: String? = null)
