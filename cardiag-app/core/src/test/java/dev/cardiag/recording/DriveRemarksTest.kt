package dev.cardiag.recording

import dev.cardiag.board.BoardListener
import dev.cardiag.car.CarProfile
import dev.cardiag.coach.Reason
import dev.cardiag.coach.Remark
import dev.cardiag.coach.SampleDrive
import dev.cardiag.coach.Trees
import dev.cardiag.coach.Watcher
import dev.cardiag.drive.DriveStore
import dev.cardiag.live.CarState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A drive in History is told what it would have been told in the car. */
class DriveRemarksTest {
    @get:Rule val folder = TemporaryFolder()
    private val verna = CarProfile.verna()
    private val store by lazy { DriveStore(folder.root, "0.1") { Long.MAX_VALUE } }

    /** Records a real drive as the app does, while a coach in the car listens to it; its remarks. */
    private fun record(): List<Remark> {
        val live = ArrayList<Remark>()
        val watcher = Watcher(Trees.load()) { live.add(it) }
        val car = CarState(verna)
        var now = 0L
        val writer = store.create(1, 1011, demo = false)
        val hears = object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) {
                writer.frame(now, line, lineLength)
                val m = car.heard(id, data, length, now)
                watcher.heard(now, car.known, m)
            }
            override fun onReply(text: String) = Unit
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        }
        SampleDrive.play(SampleDrive.ids().first(), hears, { t, a, b, c, d, e, f -> writer.motion("$t,$a,$b,$c,$d,$e,$f,"); watcher.motion(t, a, b, c, d, e, f) }) { now = it }
        writer.close()
        return live
    }

    @Test fun aPastDriveSaysWhatItSaidInTheCarAndKeepsIt() {
        val live = record().filter { it.tMs > 15_150 }
        val drive = store.list().single()
        val notes = DriveRemarks(store, verna).of(drive)!!
        val said = notes.said
        assertTrue("${notes.dots.size}", notes.dots.size > said.size && notes.dots.zipWithNext().all { (a, b) -> a.tMs < b.tMs })
        assertTrue("${said.size}", said.size > 5)
        // the car takes a second or two to be known, and a past one is known from the start; only the wording may be one turn on
        assertEquals(live.map { it.tMs to it.reason }, said.filter { it.tMs > 15_150 }.map { it.tMs to it.reason })
        assertTrue("${notes.polish.size}", notes.polish.isNotEmpty() && notes.polish.size < said.size && notes.polish.all { it.again || it.reason == Reason.HARDSTOP })
        val kept = store.cacheFile(drive.id, "said.bin")
        assertTrue(kept.exists())
        val at = kept.lastModified()
        assertEquals(notes, DriveRemarks(store, verna).of(drive))
        assertEquals("read back, not worked out again", at, kept.lastModified())
        kept.writeBytes(kept.readBytes().copyOf(30))
        assertEquals("a damaged one is made again", notes, DriveRemarks(store, verna).of(drive))
    }

    @Test fun anotherCarHasNone() {
        store.create(1, 1011, demo = false).run { val l = "t12380102030405060708".toByteArray(); for (t in 0L..20_000L step 10) frame(t, l, l.size); close() }
        assertEquals(DriveNotes(emptyList(), emptyList(), emptyList()), DriveRemarks(store, verna).of(store.list().single()))
    }

    /** Given up half way, it says nothing and keeps nothing, so that half a drive never passes for a whole one. */
    @Test fun givenUpHalfWayItKeepsNothing() {
        record()
        val drive = store.list().single()
        var asked = 0
        assertEquals(null, DriveRemarks(store, verna).of(drive) { ++asked < 3 })
        assertFalse(store.cacheFile(drive.id, "said.bin").exists())
        assertTrue("$asked", asked in 3..5)
    }
}
