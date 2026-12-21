package dev.cardiag.recording

import dev.cardiag.asking.Outcome
import dev.cardiag.asking.ScanPlan
import dev.cardiag.asking.ScanProgress
import dev.cardiag.scan.FirstCheck
import dev.cardiag.scan.engineIdOf
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * [answers] (positive replies) and [progress] (where it got to, step by step, D54) are null until read, and for a scan
 * whose files are open.
 */
class PastScan(val info: ScanInfo, val answers: Int?, val progress: ScanProgress? = null, val engineId: Int? = null)

/**
 * The scans of the car plugged in, newest first, or of every car while none is plugged in (none while a car is still
 * being listened to); kept up to date as scans pause and end. Reads storage only, never writes it, so it may run beside the [ScanClerk]. The answers of each scan are
 * counted once, after the list is shown.
 */
class ScanLibrary(
    private val store: ScanStore,
    scan: StateFlow<ScanState>,
    state: StateFlow<RecorderState>,
    /** The ids the car broadcasts, once settled ([Recorder.broadcastIds]). */
    private val carIds: () -> Set<Int>?,
    scope: CoroutineScope,
    worker: CoroutineDispatcher,
) {
    private val mutableScans = MutableStateFlow<List<PastScan>>(emptyList())
    val scans: StateFlow<List<PastScan>> = mutableScans.asStateFlow()
    private val asked = MutableStateFlow(0)
    private val counted = HashMap<Pair<String, Int>, PastScan>()

    init {
        scope.launch(worker) {
            // the car's ids settle while it is listened to, which ends the Listening refusal; other refusals come and go
            // with the car's speed and change nothing listed
            combine(scan, state, asked) { s, r, n -> listOf(s.status, s.open, s.running, s.why == ScanRefusal.LISTENING, s.needsAnswers, r.connected, n) }
                .distinctUntilChanged().collectLatest { load(it[1] as String?, it[5] as Boolean) }
        }
    }

    /** Reads the list again, as when the Scan screen opens: the car may have become known meanwhile. */
    fun refresh() { asked.value++ }

    private suspend fun load(open: String?, connected: Boolean) {
        var ids = carIds()
        // the car's ids settle about 10 s after it is first heard, which nothing else may say (a board too old to ask)
        while (ids == null && connected) {
            mutableScans.value = emptyList()
            delay(SETTLE_CHECK_MS)
            ids = carIds()
        }
        val all = try {
            when {
                ids != null -> store.knownCar(ids)?.let { store.list(it) }.orEmpty()
                connected -> emptyList()
                else -> store.list()
            }
        } catch (_: Exception) {
            emptyList() // a scan folder half written as it is read; the next change reads it again
        }
        val listed = all.map { info -> counted[info.id to info.asked]?.let { PastScan(info, it.answers, it.progress, it.engineId) } ?: PastScan(info, null) }
        mutableScans.value = listed
        for (past in listed) if (past.answers == null && past.info.id != open) {
            yield()
            val done = try { read(past.info) } catch (_: Exception) { continue }
            counted[past.info.id to past.info.asked] = done
            mutableScans.value = mutableScans.value.map { if (it === past) done else it }
        }
    }

    /** Counts the positive replies, and replays the answers through the plan to see where the scan got to (D54). */
    private fun read(info: ScanInfo): PastScan {
        val answers = store.answers(info.id)
        val engineId = engineIdOf(info, answers)
        val plan = ScanPlan.resume(info.firstCheck != FirstCheck.NotNeeded, engineId, answers, info.longSweep)
        val failed = info.firstCheck is FirstCheck.Failed
        val progress = plan.progress().let { if (failed) it.copy(step = 1, firstCheckFailed = true) else it }
        return PastScan(info, answers.count { it.outcome == Outcome.ANSWERED }, progress, engineId)
    }

    private companion object { const val SETTLE_CHECK_MS = 1_000L }
}
