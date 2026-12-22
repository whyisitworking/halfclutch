package dev.cardiag.ui

import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.PastDrive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HomeModelTest {
    private val drives = MutableStateFlow<List<PastDrive>>(emptyList())
    private fun drive(id: String, lengthMs: Long = 10_000) = PastDrive(DriveInfo(id, 0, lengthMs), null, null)
    private fun model(anyKept: Boolean) =
        HomeModel(drives, { anyKept }, { if (it == "new") listOf(2_500, 12_000) else emptyList() }, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined).home

    /** The list is empty before it is read, which must not look like a first time. */
    @Test fun notReadYetIsNotTheFirstTime() {
        val home = model(anyKept = true)
        assertNull(home.value)
        drives.value = listOf(drive("new"), drive("old"))
        assertEquals("new", home.value?.last?.past?.info?.id)
    }

    @Test fun withoutADriveItIsTheFirstTime() {
        val home = model(anyKept = false)
        assertNotNull(home.value); assertNull(home.value?.last)
        drives.value = listOf(drive("new"))
        assertEquals("new", home.value?.last?.past?.info?.id)
    }

    /** The sample drive of older versions may still be in History (D59); it was never the user's own. */
    @Test fun anOldSampleIsNotTheLastDrive() {
        val sample = PastDrive(DriveInfo("sample", 5, 6_000, demo = true), null, null)
        drives.value = listOf(sample, drive("new"))
        assertEquals("new", model(anyKept = true).value?.last?.past?.info?.id)
        drives.value = listOf(sample)
        val home = model(anyKept = false).value
        assertNotNull(home); assertNull(home?.last)
    }

    @Test fun theMarksArePartsOfTheDrive() {
        drives.value = listOf(drive("new"))
        assertEquals(listOf(.25f, 1f), model(anyKept = true).value?.last?.marks)
        drives.value = listOf(drive("new", lengthMs = 0))
        assertEquals("a drive of no length", listOf(1f, 1f), model(anyKept = true).value?.last?.marks)
    }
}
