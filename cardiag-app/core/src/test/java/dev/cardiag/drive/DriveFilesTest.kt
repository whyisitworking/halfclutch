package dev.cardiag.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DriveFilesTest {
    @get:Rule val folder = TemporaryFolder()
    private var free = 10_000_000_000L
    private fun store() = DriveStore(folder.root, appVersion = "0.1") { free }
    private val line = "t2C080100000000000000".toByteArray()
    private fun DriveWriter.frame(tMs: Long) = frame(tMs, line, line.size)
    private fun DriveStore.rawLines(id: String) = lines(id).map { (tMs, text) -> "$tMs $text" }

    @Test fun canlogCanReadIt() {
        val store = store()
        val writer = store.create(1_797_616_209_055, boardVersion = 1011, demo = false)
        writer.frame(0)
        writer.close()
        val text = java.util.zip.GZIPInputStream(File(folder.root, "${writer.id}/raw-0.log.gz").inputStream()).reader().readText()
        assertEquals("# start_epoch_ms=1797616209055 port=usb\n0 t2C080100000000000000\n", text)
    }

    /** A drive marked ended has all of its raw log and motion on storage: the last rows before close are there. */
    @Test fun anEndedDriveHasEverythingItWasGiven() {
        val store = store()
        val writer = store.create(1_000, 1011, demo = false)
        writer.frame(10)
        writer.motion("10,1,2,3,4,5,6,1013")
        writer.close()
        assertTrue(store.list().single().ended)
        assertTrue(File(folder.root, "${writer.id}/motion.csv").readText().endsWith("10,1,2,3,4,5,6,1013\n"))
        val text = java.util.zip.GZIPInputStream(File(folder.root, "${writer.id}/raw-0.log.gz").inputStream()).reader().readText()
        assertTrue(text.endsWith("10 t2C080100000000000000\n"))
    }

    /** A raw part lost from the middle of a drive: the drive goes on in a new part, and no part is written over. */
    @Test fun aDriveWithAMissingPartGoesOnInANewOne() {
        val store = store()
        val writer = store.create(1_000, 1011, demo = false).apply { frame(0); close() }
        store.reopen(writer.id).apply { frame(5_000); close() }
        File(folder.root, "${writer.id}/raw-0.log.gz").delete()
        store.reopen(writer.id).apply { frame(9_000); close() }
        assertEquals(listOf("raw-1.log.gz", "raw-2.log.gz"), File(folder.root, writer.id).list()!!.filter { it.startsWith("raw-") }.sorted())
        assertTrue(java.util.zip.GZIPInputStream(File(folder.root, "${writer.id}/raw-1.log.gz").inputStream()).reader().readText().contains("5000 "))
    }

    @Test fun closedDriveIsListed() {
        val store = store()
        store.create(1_000, 1011, demo = false).apply { frame(0); frame(4_000); close() }
        val info = store.list().single()
        assertEquals(4_000, info.lengthMs)
        assertEquals(2, info.frames)
        assertTrue(info.ended)
        assertEquals(1011, info.boardVersion)
        assertNull(info.rawStoppedAtMs)
    }

    @Test fun killedMidDrive() {
        val writer = store().create(1_000, 1011, demo = false)
        for (i in 0 until 1_000) writer.frame(i * 5L)
        writer.tick(5_001)
        for (i in 1_000 until 1_100) writer.frame(i * 5L)
        // the app dies here: nothing is closed
        val after = store()
        assertFalse(after.list().single().ended)
        after.recover()
        val info = after.list().single()
        assertTrue(info.ended)
        assertTrue("${info.frames}", info.frames >= 1_000)
        val lines = after.rawLines(info.id)
        assertEquals(info.frames, lines.size.toLong())
        assertEquals(lines.last().substringBefore(' ').toLong(), info.lengthMs)
    }

    @Test fun diedBeforeTheFirstFlush() {
        store().create(1_000, 1011, demo = false).frame(0)
        val after = store()
        after.recover()
        assertTrue(after.list().single().ended)
    }

    @Test fun flushesEveryFiveSeconds() {
        val store = store()
        val writer = store.create(1_000, 1011, demo = false)
        writer.frame(10)
        writer.tick(4_999)
        assertEquals(0, store.rawLines(writer.id).size)
        writer.tick(5_000)
        assertEquals(1, store.rawLines(writer.id).size)
        writer.frame(5_010)
        writer.tick(9_000)
        assertEquals(1, store.rawLines(writer.id).size)
        writer.tick(10_000)
        assertEquals(2, store.rawLines(writer.id).size)
    }

    @Test fun nearlyFullKeepsMarksAndMotion() {
        val store = store()
        val writer = store.create(1_000, 1011, demo = false)
        writer.frame(0)
        free = 499_999_999
        writer.tick(5_000)
        writer.frame(6_000)
        writer.mark(Mark(6_500, "you", "button"))
        writer.motion("6600,0,0,9.8,0,0,0,")
        writer.close()
        assertEquals(1, store.rawLines(writer.id).size)
        assertEquals(5_000L, store.list().single().rawStoppedAtMs)
        assertEquals(listOf(Mark(6_500, "you", "button")), store.marks(writer.id))
        assertTrue(File(folder.root, "${writer.id}/motion.csv").readText().endsWith("6600,0,0,9.8,0,0,0,\n"))
    }

    @Test fun roomAgainResumesTheRawLog() {
        val store = store()
        val writer = store.create(1_000, 1011, demo = false)
        free = 1
        writer.tick(5_000)
        free = 10_000_000_000
        writer.tick(10_000)
        writer.frame(10_001)
        writer.close()
        assertEquals(1, store.rawLines(writer.id).size)
        assertTrue(store.list().single().gaps.any { it.why == "full" })
    }

    @Test fun reopenAddsAGap() {
        val store = store()
        val first = store.create(1_000, 1011, demo = false).apply { frame(0); frame(1_000); close() }
        store.reopen(first.id).apply { gap(Gap(1_000, 11_000, "cable")); frame(11_000); close() }
        assertEquals(listOf("0", "1000", "11000"), store.rawLines(first.id).map { it.substringBefore(' ') })
        val info = store.list().single()
        assertEquals(listOf(Gap(1_000, 11_000, "cable")), info.gaps)
        assertEquals(3, info.frames)
        assertEquals(11_000, info.lengthMs)
    }

    @Test fun damagedInfoFileIsRebuilt() {
        val store = store()
        val writer = store.create(5_000, 1011, demo = false).apply { frame(0); frame(700); mark(Mark(300, "you", "button")); close() }
        File(folder.root, "${writer.id}/drive.json").writeText("")
        val after = store()
        after.recover()
        val info = after.list().single()
        assertEquals(700, info.lengthMs)
        assertEquals(5_000, info.startedAtMs)
        assertEquals(2, info.frames)
        assertEquals(1, after.marks(info.id).size)
    }

    @Test fun aPastDriveCanBeMarked() {
        val store = store()
        val writer = store.create(1_000, 1011, demo = false).apply { mark(Mark(9_000, "you", "button")); close() }
        store.mark(writer.id, Mark(4_000, "you", "button"))
        assertEquals(listOf(9_000L, 4_000L), store().marks(writer.id).map { it.tMs })
    }

    @Test fun motionThatLacksAReadingIsLeftOut() {
        val store = store()
        val writer = store.create(1_000, 1011, demo = false).apply { motion("0,,,,.1,.2,.3,"); motion("100,1,2,3,.1,.2,.3,"); motion("200,1,2"); close() }
        assertEquals(listOf(100L), store.motion(writer.id).map { it.tMs })
        assertEquals(listOf(1f, 2f, 3f, .1f, .2f, .3f), store.motion(writer.id).single().v.toList())
    }

    @Test fun halfWrittenMarkIsSkipped() {
        val store = store()
        val writer = store.create(1_000, 1011, demo = false).apply { mark(Mark(1, "you", "button")); close() }
        File(folder.root, "${writer.id}/marks.jsonl").appendText("{\"tMs\":5,\"by")
        assertEquals(1, store.marks(writer.id).size)
    }

    @Test fun newestFirstAndTwoInTheSameSecond() {
        val store = store()
        store.create(1_000, 1011, demo = false).close()
        store.create(1_000, 1011, demo = true).close()
        store.create(90_000, 1011, demo = false).close()
        assertEquals(listOf(90_000L, 1_000L, 1_000L), store.list().map { it.startedAtMs })
        assertEquals(3, store.list().map { it.id }.toSet().size)
    }

    /** A full phone must not stop the app from opening. */
    @Test fun recoveryThatCannotWriteIsSurvived() {
        val writer = store().create(1_000, 1011, demo = false).apply { frame(0); tick(5_000) }
        val drive = File(folder.root, writer.id)
        drive.setWritable(false)
        try { store().recover() } finally { drive.setWritable(true) }
        store().recover()
        assertTrue("recovered once there is room", store().list().single().ended)
    }

    @Test fun aDriveThatCannotStartLeavesNothingBehind() {
        folder.root.resolve("7").mkdirs()
        folder.root.resolve("7/marks.jsonl").mkdirs() // in the way of the marks
        folder.root.resolve("7/marks.jsonl").deleteRecursively(); folder.root.resolve("7").delete()
        val broken = DriveStore(folder.root, "0.1") { throw java.io.IOException("storage gone") }
        try { broken.create(7, 1011, demo = false) } catch (_: java.io.IOException) { }
        assertEquals(emptyList<DriveInfo>(), store().list())
        assertEquals(0, folder.root.list()!!.size)
    }

    @Test fun damagedLinesAreCounted() {
        val writer = store().create(1, 1011, demo = false).apply { damaged(); damaged(); close() }
        assertEquals(2, store().list().single { it.id == writer.id }.damagedLines)
    }
}
