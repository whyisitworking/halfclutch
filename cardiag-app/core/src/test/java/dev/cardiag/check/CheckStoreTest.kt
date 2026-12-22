package dev.cardiag.check

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CheckStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { File(folder.root, "engine-check.json") }

    @Test fun keepsTheLastCheck() {
        assertNull(CheckStore(file).read())
        val found = EngineCheck(5, listOf(Problem("P0401", "x", Sureness.STORED, permanent = true), Problem("P1188", null, Sureness.PENDING)), light = true)
        CheckStore(file).write(found)
        assertEquals(found, CheckStore(file).read())
        val none = EngineCheck(6, emptyList())
        CheckStore(file).write(none)
        assertEquals(none, CheckStore(file).read())
    }

    @Test fun aFileFromBeforeCompleteWasToldIsNotComplete() {
        file.writeText("{\"atMs\":5,\"problems\":[],\"light\":false}")
        assertEquals(EngineCheck(5, emptyList(), light = false, complete = false), CheckStore(file).read())
        val whole = EngineCheck(6, emptyList(), complete = true)
        CheckStore(file).write(whole)
        assertEquals(whole, CheckStore(file).read())
    }

    @Test fun aDamagedFileIsNoCheck() {
        file.writeText("{\"atMs\":")
        assertNull(CheckStore(file).read())
    }
}
