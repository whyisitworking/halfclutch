package dev.cardiag.recording

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import dev.cardiag.scan.ScanEngine
import dev.cardiag.scan.ScanInfo
import dev.cardiag.scan.ScanStatus
import dev.cardiag.scan.ScanStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScanLibraryTest {
    @get:Rule val folder = TemporaryFolder()
    private val store by lazy { ScanStore(folder.root) }
    private val scan = MutableStateFlow(ScanState())
    private val state = MutableStateFlow(RecorderState())
    @Volatile private var ids: Set<Int>? = null
    private val scope = CoroutineScope(Dispatchers.Default)
    private val library by lazy { ScanLibrary(store, scan, state, { ids }, scope, Dispatchers.Default) }

    @After fun end() = scope.cancel()

    private fun scanOf(car: Set<Int>, at: Long, answered: Int, refused: Int): String {
        val w = store.create(ScanInfo("", store.carFor(car), at, ScanEngine.OFF, status = ScanStatus.Done))
        for (i in 0 until answered + refused) {
            val outcome = if (i < answered) Outcome.ANSWERED else Outcome.REFUSED
            w.answer(Answer(Request.of(0x7A0, 0x21, i)!!, outcome, null, 3, byteArrayOf(0x61, i.toByte(), 0), 10L + i, 0x7A8))
        }
        w.info { it.copy(asked = answered + refused) }
        w.close()
        return w.id
    }

    private fun until(what: (List<PastScan>) -> Boolean) = runBlocking { withTimeout(10_000) { library.scans.first(what) } }

    @Test fun theScansOfThisCarNewestFirstWithTheirAnswers() {
        val one = setOf(0x100, 0x200)
        val old = scanOf(one, 1_000, answered = 3, refused = 2)
        val new = scanOf(one, 2_000, answered = 1, refused = 0)
        val other = scanOf(setOf(0x300, 0x400), 3_000, answered = 5, refused = 0)
        val all = until { it.size == 3 && it.all { s -> s.answers != null } }
        assertEquals("every car's while none is plugged in", listOf(other, new, old), all.map { it.info.id })
        ids = one
        library.refresh()
        val mine = until { it.size == 2 && it.all { s -> s.answers != null } }
        assertEquals(listOf(new to 1, old to 3), mine.map { it.info.id to it.answers })
        ids = setOf(0x555)
        library.refresh()
        until { it.isEmpty() }
        ids = null
        state.value = RecorderState(link = Link.LISTENING)
        Thread.sleep(200)
        assertEquals("none while the car plugged in is not known yet", 0, library.scans.value.size)
        ids = one
        until { it.size == 2 } // nothing else changed: the ids settling is enough
        ids = null
        state.value = RecorderState()
        until { it.size == 3 }
    }

    @Test fun aScanBeingWrittenIsNotCounted() {
        val id = scanOf(setOf(0x100), 1_000, answered = 2, refused = 0)
        scan.value = ScanState(open = id)
        library
        val listed = until { it.size == 1 }
        Thread.sleep(200)
        assertEquals(null, library.scans.value.single().answers)
        scan.value = ScanState(status = ScanStatus.Done)
        until { it.single().answers == 2 }
        assertEquals(1, listed.size)
    }
}
