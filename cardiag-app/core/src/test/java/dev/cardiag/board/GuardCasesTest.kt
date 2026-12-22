package dev.cardiag.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The `both` cases of firmware/tests/shared/guard-cases.txt, run through [SimBoard] after `O`. The board's guard
 * (firmware/core/guard.c) is the authority and runs every case in firmware/tests/test_guard.c; here SimBoard must
 * judge the same frames the same way. Gradle runs this in cardiag-app/core/.
 */
class GuardCasesTest {
    private class Case(val line: Int, val heard: List<Int>, val id: String, val bytes: List<Int>, val allow: Boolean, val both: Boolean)

    private val cases: List<Case> = File("../../firmware/tests/shared/guard-cases.txt").readLines().mapIndexedNotNull { i, raw ->
        val text = raw.substringBefore('#').trim()
        if (text.isEmpty()) return@mapIndexedNotNull null
        val f = text.split('|').map { it.trim() }
        require(f.size == 5) { "line ${i + 1} is not a case" }
        val heard = if (f[0] == "-") emptyList() else f[0].split(',').map { it.trim().toInt(16) }
        val bytes = if (f[2] == "-") emptyList() else f[2].split(Regex("\\s+")).map { it.toInt(16) }
        val allow = when (f[3]) { "allow" -> true; "refuse" -> false; else -> error("line ${i + 1}: verdict ${f[3]}") }
        val both = when (f[4]) { "both" -> true; "board" -> false; else -> error("line ${i + 1}: ${f[4]}") }
        Case(i + 1, heard, f[1], bytes, allow, both)
    }

    @Test fun theFileHasCasesForBoth() {
        assertTrue(cases.count { it.both } > 0)
        assertTrue(cases.any { it.both && it.allow })
        assertTrue(cases.any { it.both && !it.allow })
    }

    /** SimBoard takes only `t` lines of 8 bytes, as the app sends them; anything else is the board's alone. */
    @Test fun everyBothCaseIsAStandardFrameOfEightBytes() {
        for (c in cases.filter { it.both }) {
            assertTrue("line ${c.line}", c.id.all { it in "0123456789ABCDEFabcdef" } && c.id.length <= 3)
            assertEquals("line ${c.line}", 8, c.bytes.size)
        }
    }

    @Test fun simBoardJudgesEveryBothCaseAsTheBoardDoes() {
        val differ = cases.filter { it.both }.mapNotNull { c ->
            val allowed = judge(c)
            if (allowed == c.allow) null else "line ${c.line}: board ${verdict(c.allow)}, SimBoard ${verdict(allowed)}"
        }
        assertEquals(differ.joinToString("\n"), emptyList<String>(), differ)
    }

    private fun verdict(allow: Boolean) = if (allow) "allow" else "refuse"

    /** A fresh board that has heard [Case.heard] from the car, opened with `O`, then asked to send the case's frame. */
    private fun judge(c: Case): Boolean {
        val clock = FakeClock()
        val heard = c.heard.map { TimedLine(0, "t%03X0".format(it)) }
        val board = SimBoard(heard, clock, version = "V1015", loop = false, wait = { clock.ms += it }, openAfterMs = 0)
        val buffer = ByteArray(4096)
        fun say(text: String): String {
            board.write((text + "\r").toByteArray())
            val sb = StringBuilder()
            val end = clock.ms + 50
            while (clock.ms < end) { val n = board.read(buffer, 10); if (n > 0) sb.append(String(buffer, 0, n, Charsets.ISO_8859_1)) }
            return sb.toString()
        }
        assertEquals("\r", say("O").take(1))
        val frame = "t" + c.id.uppercase().padStart(3, '0') + "8" + c.bytes.joinToString("") { "%02X".format(it) }
        val reply = say(frame)
        val refused = reply.startsWith('\u0007')
        assertTrue("line ${c.line}: $reply", refused || reply.startsWith("z\r"))
        return !refused
    }
}
