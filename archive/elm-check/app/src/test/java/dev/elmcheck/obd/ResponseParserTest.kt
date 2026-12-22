package dev.elmcheck.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ResponseParserTest {

    private val vinAscii = "1D4GP00R55B123456".map { it.code }

    // Multi-line VIN reply as printed by an ELM327 with headers on (ELM327 datasheet example).
    private val vinHeadersOn = listOf(
        "7E8 10 14 49 02 01 31 44 34",
        "7E8 21 47 50 30 30 52 35 35",
        "7E8 22 42 31 32 33 34 35 36",
    )

    @Test fun reassemblesHeadersOnMultiFrame() {
        val r = ResponseParser.parse(vinHeadersOn, Bus.CAN_11)
        assertTrue(r.problems.toString(), r.problems.isEmpty())
        assertEquals(1, r.messages.size)
        assertEquals("7E8", r.messages[0].ecu)
        assertEquals(listOf(0x49, 0x02, 0x01) + vinAscii, r.messages[0].data)
        assertEquals(3, r.frameCount)
    }

    @Test fun reassemblesHeadersOnWithSpacesOff() {
        val r = ResponseParser.parse(vinHeadersOn.map { it.replace(" ", "") }, Bus.CAN_11)
        assertTrue(r.problems.toString(), r.problems.isEmpty())
        assertEquals(listOf(0x49, 0x02, 0x01) + vinAscii, r.messages.single().data)
        assertEquals(3, r.frameCount)
    }

    @Test fun reassemblesNumberedHeadersOffFormat() {
        // Same reply with headers off (also the datasheet's example).
        val r = ResponseParser.parse(
            listOf("014", "0: 49 02 01 31 44 34", "1: 47 50 30 30 52 35 35", "2: 42 31 32 33 34 35 36"), Bus.CAN_11,
        )
        assertTrue(r.problems.isEmpty())
        assertTrue(r.headersMissing)
        assertEquals(listOf(0x49, 0x02, 0x01) + vinAscii, r.messages.single().data)
    }

    @Test fun detectsLostConsecutiveFrame() {
        val r = ResponseParser.parse(listOf(vinHeadersOn[0], vinHeadersOn[2]), Bus.CAN_11)
        assertTrue(r.problems.any { "jumped from 1 to 2" in it })
        assertTrue(r.problems.any { "cut short" in it })
    }

    @Test fun detectsLostFirstFrame() {
        val r = ResponseParser.parse(vinHeadersOn.drop(1), Bus.CAN_11)
        assertTrue(r.problems.any { "no first frame" in it })
        assertTrue(r.messages.isEmpty())
    }

    @Test fun singleFramesFromTwoEcusAndPaddingIgnored() {
        val r = ResponseParser.parse(
            listOf("7E8 06 41 00 BE 3E B8 11 AA", "7E9 06 41 00 80 00 00 00 AA"), Bus.UNKNOWN,
        )
        assertTrue(r.problems.isEmpty())
        assertEquals(listOf("7E8", "7E9"), r.messages.map { it.ecu })
        assertEquals(listOf(0x41, 0x00, 0xBE, 0x3E, 0xB8, 0x11), r.messages[0].data)
    }

    @Test fun flagsMissingHeaders() {
        val r = ResponseParser.parse(listOf("41 00 BE 3E B8 11"), Bus.CAN_11)
        assertTrue(r.headersMissing)
        assertEquals(listOf(0x41, 0x00, 0xBE, 0x3E, 0xB8, 0x11), r.messages.single().data)
    }

    @Test fun garbageLineIsAProblem() {
        val r = ResponseParser.parse(listOf("7E8 06 41 0C 0X 1A"), Bus.CAN_11)
        assertFalse(r.problems.isEmpty())
    }

    @Test fun klineDropsHeaderAndChecksum() {
        val r = ResponseParser.parse(listOf("48 6B 10 41 0C 0C 80 B4"), Bus.KLINE)
        assertEquals("10", r.messages.single().ecu)
        assertEquals(listOf(0x41, 0x0C, 0x0C, 0x80), r.messages.single().data)
    }
}

class ReadOnlyGuardTest {
    @Test fun allowsReadServices() {
        listOf("0100", "010C", "03", "0902", "2101", "22F190", "1A90").forEach { ReadOnlyGuard.check(it) }
    }

    @Test fun refusesWritesAndSessions() {
        listOf("04", "1003", "1101", "14FFFFFF", "2701", "2EF19000", "3101FF00", "3E00").forEach {
            assertTrue(it, runCatching { ReadOnlyGuard.check(it) }.isFailure)
        }
    }

    @Test fun rawFramesAllowOnlyReadRequestsAndFlowControl() {
        ReadOnlyGuard.checkRawFrame("0221010000000000")
        ReadOnlyGuard.checkRawFrame("021A900000000000")
        ReadOnlyGuard.checkRawFrame("3004000000000000")
        ReadOnlyGuard.checkRawFrame("30000A0000000000")
        val refused = listOf(
            "0210030000000000", // start diagnostic session
            "0227010000000000", // security access
            "043B010203000000", // write
            "0114000000000000", // clear codes
            "0221010000000001", // stray byte after the request
            "1008210100000000", // first frame of a longer request
            "3100000000000000", // flow control: wait
            "3200000000000000", // flow control: overflow
            "3004000000000001", // stray byte after flow control
            "300400",           // too short to be a raw frame
            "2100000000000000", // consecutive frame
        )
        for (f in refused) {
            try { ReadOnlyGuard.checkRawFrame(f); fail("should refuse $f") } catch (_: IllegalArgumentException) {}
        }
    }
}
