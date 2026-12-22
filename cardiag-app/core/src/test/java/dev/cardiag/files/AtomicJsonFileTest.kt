package dev.cardiag.files

import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicJsonFileTest {
    @get:Rule val folder = TemporaryFolder()

    @Serializable private data class Note(val text: String, val count: Int = 1)

    private val file get() = folder.root.resolve("note.json")
    private fun store(f: File = file) = AtomicJsonFile(f, Note.serializer())

    @Test fun aWrittenValueIsReadBack() {
        store().write(Note("a", 2))
        assertEquals(Note("a", 2), store().read())
        store().write(Note("b"))
        assertEquals(Note("b"), store().read())
        assertFalse(folder.root.resolve("note.json.new").exists())
    }

    /** Defaults are left out, unknown fields skipped: the bytes the stores have always kept. */
    @Test fun keepsTheSameBytes() {
        store().write(Note("a"))
        assertEquals("{\"text\":\"a\"}", file.readText())
        file.writeText("{\"text\":\"b\",\"later\":true}")
        assertEquals(Note("b"), store().read())
    }

    @Test fun noFileOrADamagedOneIsNull() {
        assertNull(store().read())
        file.writeText("{\"text\": \"a")
        assertNull(store().read())
        file.writeText("not json at all")
        assertNull(store().read())
        file.delete()
        file.mkdirs()
        assertNull(store().read())
    }

    /** Storage that fails keeps nothing new, leaves nothing behind and throws nothing. */
    @Test fun aFailedWriteKeepsTheOld() {
        store().write(Note("old"))
        folder.root.resolve("note.json.new").mkdirs()
        store().write(Note("new"))
        assertEquals(Note("old"), store().read())
        assertFalse(folder.root.resolve("note.json.new").exists())
        store(folder.root.resolve("gone/note.json")).write(Note("x"))
        assertFalse(folder.root.resolve("gone").exists())
    }

    @Test fun deleteRemovesIt() {
        store().write(Note("a"))
        store().delete()
        assertNull(store().read())
        assertFalse(file.exists())
    }
}
