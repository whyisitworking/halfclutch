package dev.cardiag.check

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import dev.cardiag.check.CodeList.Listed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Replies as ISO 15031-5 (03, 07, 0A) and ISO 14230-3 (18) lay them out. */
class CodeListTest {
    private fun answer(hex: String, outcome: Outcome = Outcome.ANSWERED, declared: Int? = null): Answer {
        val b = hex.split(" ").filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()
        return Answer(Request.of(EngineQuestions.ENGINE, 0x03)!!, outcome, null, declared ?: b.size, b, 0)
    }

    private fun standard(hex: String) = CodeList.standard(answer(hex), Sureness.STORED)!!
    private fun CodeList.names() = codes.map { it.code }

    @Test fun noCodes() {
        for (hex in listOf("43 00", "43", "43 00 00 00", "43 00 00 00 00 00 00")) {
            val l = standard(hex)
            assertTrue(hex, l.whole)
            assertEquals(hex, emptyList<Listed>(), l.codes)
        }
    }

    @Test fun eachLetterAndDigit() {
        assertEquals(listOf("P0401", "P1188"), standard("43 02 04 01 11 88").names())
        assertEquals(listOf("C0035", "B1A2F", "U0100", "P2BAD", "U3FFF"), standard("43 05 40 35 9A 2F C1 00 2B AD FF FF").names())
    }

    @Test fun aReplyWithoutACountDropsItsPadding() {
        val l = standard("43 04 01 00 00 00 00")
        assertEquals(listOf("P0401"), l.names())
        assertTrue(l.whole)
    }

    @Test fun aCountThatDoesNotMatchIsNotWhole() {
        assertFalse(standard("43 01").whole)
        assertFalse(standard("43 02 04 01 00 00").whole)
        assertFalse(standard("43 00 04 01").whole)
        assertEquals(listOf("P0401"), standard("43 00 04 01").names())
    }

    @Test fun aReplyCutShortKeepsTheCodesThatCame() {
        // a first frame alone: 6 of 8 bytes, so two codes and half of the third
        val l = CodeList.standard(answer("43 03 04 01 02 99", Outcome.CUT_SHORT, declared = 8), Sureness.STORED)!!
        assertEquals(listOf("P0401", "P0299"), l.names())
        assertFalse(l.whole)
        assertFalse(CodeList.standard(answer("43 03 04 01 02 99", Outcome.GAP, declared = 8), Sureness.STORED)!!.whole)
    }

    @Test fun noListAtAll() {
        for (o in listOf(Outcome.REFUSED, Outcome.NO_REPLY, Outcome.NOT_SENT, Outcome.OTHER_ID)) {
            assertNull(CodeList.standard(answer("", o), Sureness.STORED))
            assertNull(CodeList.byStatus(answer("", o)))
        }
    }

    @Test fun theMakersListHasAStatusForEachCode() {
        val l = CodeList.byStatus(answer("58 04 11 88 60 04 01 20 02 99 40 23 14 E0"))!!
        assertTrue(l.whole)
        assertEquals(
            listOf(Listed("P1188", Sureness.STORED), Listed("P0401", Sureness.STORED), Listed("P0299", Sureness.PENDING), Listed("P2314", Sureness.STORED)),
            l.codes,
        )
    }

    /** Status 00: the engine lists the code and says it was not detected. */
    @Test fun aCodeNotDetectedIsNoProblemAndTheListIsWhole() {
        val l = CodeList.byStatus(answer("58 02 11 88 00 04 01 60"))!!
        assertEquals(listOf("P0401"), l.names())
        assertTrue(l.whole)
        assertTrue(CodeList.byStatus(answer("58 01 11 88 00"))!!.whole)
    }

    /** Bengali writes its own digits. */
    @Test fun codesAreWrittenTheSameInEveryLanguage() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("bn-IN"))
        try {
            assertEquals(listOf("P2463"), standard("43 01 24 63").names())
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun theMakersListEmptyAndBroken() {
        for (hex in listOf("58 00", "58")) {
            val l = CodeList.byStatus(answer(hex))!!
            assertTrue(hex, l.whole && l.codes.isEmpty())
        }
        assertFalse(CodeList.byStatus(answer("58 02 11 88 60"))!!.whole)
        assertFalse(CodeList.byStatus(answer("58 01"))!!.whole)
    }
}
