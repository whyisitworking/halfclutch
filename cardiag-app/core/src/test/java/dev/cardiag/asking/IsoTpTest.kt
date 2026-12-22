package dev.cardiag.asking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IsoTpTest {
    /** firmware/core/can_ids.h holds the same. */
    @Test fun matchesTheFirmware() {
        assertEquals(0x7DF, IsoTp.FUNCTIONAL)
        assertEquals(0x7E8..0x7EF, IsoTp.BROADCAST_REPLIES)
        assertEquals(IsoTp.FUNCTIONAL + 9..IsoTp.FUNCTIONAL + 16, IsoTp.BROADCAST_REPLIES)
        assertEquals(0x700..0x7F7, IsoTp.MODULE_IDS)
        assertEquals(8, IsoTp.REPLY_OFFSET)
        assertEquals(0x30.toByte(), IsoTp.FLOW_CONTROL)
        assertEquals(5_500L, IsoTp.PLEASE_WAIT_MS)
    }

    /** The functional id is written once; comments may name it. */
    @Test fun nothingElseWritesTheFunctionalId() {
        val comments = Regex("//[^\n]*|/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        val literal = Regex("0x7DF\\b", RegexOption.IGNORE_CASE)
        val code = File("src/main/java").walk().filter { it.extension == "kt" && it.name != "IsoTp.kt" }.toList()
        assertTrue(code.any { it.name == "Asker.kt" })
        val leaks = code.filter { literal.containsMatchIn(it.readText().replace(comments, "")) }.map { it.name }
        assertEquals(emptyList<String>(), leaks)
    }
}
