package dev.cardiag.scan

import dev.cardiag.asking.Answer
import dev.cardiag.asking.IsoTp

/**
 * The request id a scan's first check went to, needed to replay its answers: kept in scan.json since D54; for an older
 * scan, read from its first answer when it had a first check. Null for the broadcast, or a scan that skipped the check.
 */
fun engineIdOf(info: ScanInfo, answers: List<Answer>): Int? {
    info.engineId?.let { return it.toIntOrNull(16) }
    if (info.firstCheck == FirstCheck.NotNeeded) return null
    return answers.firstOrNull()?.request?.to?.takeIf { it != IsoTp.FUNCTIONAL }
}
