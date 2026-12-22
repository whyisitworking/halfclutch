package dev.cardiag.share

import dev.cardiag.car.CarCheck
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import dev.cardiag.recording.check
import java.io.OutputStream

/**
 * Writes a drive as one zip for someone else: what the car broadcast by itself and what was asked of it and
 * answered (D46), the notes, and, if it is the car of [profile], what its bytes mean. Every VIN in [vins], and
 * any in the drive's own replies, is blanked. Slow for a long drive.
 */
fun DriveStore.share(id: String, profile: CarProfile, to: OutputStream, vins: List<ByteArray> = emptyList()) =
    if (check(id, profile, whole = true).known == true) export(id, { it in profile.ids || CarCheck.isAsked(it) }, mapOf("signals.json" to profile.text), to, vins)
    else export(id, CarCheck::isShared, emptyMap(), to, vins)
