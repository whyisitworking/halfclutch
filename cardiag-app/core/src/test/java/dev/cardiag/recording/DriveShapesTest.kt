package dev.cardiag.recording

import dev.cardiag.board.readCanlog
import dev.cardiag.car.CarProfile
import dev.cardiag.drive.DriveStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DriveShapesTest {
    @get:Rule val folder = TemporaryFolder()
    private val verna = CarProfile.verna()
    private val store by lazy { DriveStore(folder.root, "0.1") { Long.MAX_VALUE } }

    private fun drive(log: String): String {
        val w = store.create(1, 1011, demo = false)
        for (l in javaClass.getResourceAsStream(log)!!.use { readCanlog(it) }) w.frame(l.tMs, l.text.toByteArray(), l.text.length)
        w.close()
        return w.id
    }

    @Test fun showsTheWholeDriveAndItsPeak() {
        val id = drive("/pull.log")
        val shape = DriveShapes(store, verna).of(store.list().single())
        assertEquals(DriveShapes.POINTS, shape.rpm.size)
        assertTrue("${shape.rpm.max()}", shape.rpm.max() in 3_400f..3_550f)
        assertTrue(shape.effort.max() > .5f)
        // kept beside the drive, so a long one is worked out only once
        File(folder.root, "$id/raw-0.log.gz").delete()
        assertEquals(shape.rpm.toList(), DriveShapes(store, verna).of(store.list().single()).rpm.toList())
    }

    @Test fun anEmptyDriveIsAFlatLine() {
        store.create(1, 1011, demo = false).close()
        assertTrue(DriveShapes(store, verna).of(store.list().single()).rpm.all { it == 0f })
    }

    @Test fun aStoppedEngineMakesNoEffort() {
        drive("/engine-off.log")
        assertTrue(DriveShapes(store, verna).of(store.list().single()).effort.all { it == 0f })
    }
}
