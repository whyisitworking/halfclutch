package dev.cardiag.recording

import dev.cardiag.board.readCanlog
import dev.cardiag.car.CarProfile
import dev.cardiag.coach.CoachSummary
import dev.cardiag.coach.DriveCoach
import dev.cardiag.drive.DriveStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DriveLibraryTest {
    @get:Rule val folder = TemporaryFolder()
    private val store by lazy { DriveStore(folder.root, "0.1") { Long.MAX_VALUE } }
    private val verna = CarProfile.verna()
    private val state = MutableStateFlow(RecorderState())
    private val scope = CoroutineScope(Dispatchers.Default)
    private val library by lazy { DriveLibrary(store, DriveShapes(store, verna), state, scope, Dispatchers.Default) }

    @After fun end() = scope.cancel()

    private fun record(startedAtMs: Long): String = store.create(startedAtMs, 1011, demo = false).run {
        for (l in DriveLibraryTest::class.java.getResourceAsStream("/pull.log")!!.use { readCanlog(it) }) frame(l.tMs, l.text.toByteArray(), l.text.length)
        close()
        id
    }

    private fun until(what: (List<PastDrive>) -> Boolean) = runBlocking { withTimeout(10_000) { library.drives.first(what) } }

    @Test fun listsNewestFirstAndDrawsThem() {
        val old = record(1_000); val new = record(2_000)
        val drives = until { it.size == 2 && it.all { d -> d.shape != null } }
        assertEquals(listOf(new, old), drives.map { it.info.id })
        assertTrue(drives.all { it.shape!!.rpm.max() > 3_000 })
    }

    @Test fun aDriveCarriesWhatTheCoachSaid() {
        val id = record(1_000)
        until { it.size == 1 && it.single().coach == null }
        val said = DriveCoach(CoachSummary(5, 12, "Twelve minutes.", emptyList(), emptyList()), null)
        store.saveCoach(id, said)
        library.refresh()
        assertEquals(said, until { it.single().coach != null }.single().coach)
    }

    @Test fun theDriveBeingRecordedIsNotAPastOne() {
        val id = record(1_000)
        state.value = state.value.copy(driveId = id)
        library
        until { it.isEmpty() }
        state.value = state.value.copy(driveId = null, drives = 1)
        until { it.size == 1 }
    }
}
