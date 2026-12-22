package dev.cardiag.share

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import dev.cardiag.asking.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class VinMaskTest {
    private val vin = "ABCDEFGH123456789".toByteArray()
    private val x17 = "X".repeat(17).toByteArray()

    private fun answer(to: Int, vararg payload: Int, bytes: ByteArray, outcome: Outcome = Outcome.ANSWERED) =
        Answer(Request.of(to, *payload)!!, outcome, null, bytes.size, bytes, 10, to + 8)

    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

    @Test fun vinFromAServiceNineReplyWithAndWithoutCount() {
        val with = byteArrayOf(0x49, 0x02, 0x01) + vin
        assertArrayEquals(vin, VinMask.find(listOf(answer(0x7E0, 9, 2, bytes = with))))
        val without = byteArrayOf(0x49, 0x02) + vin
        assertArrayEquals(vin, VinMask.find(listOf(answer(0x7E0, 9, 2, bytes = without))))
    }

    @Test fun vinFromAKwpReply() {
        assertArrayEquals(vin, VinMask.find(listOf(answer(0x7E0, 0x1A, 0x90, bytes = byteArrayOf(0x5A, 0x90.toByte()) + vin))))
    }

    @Test fun vinFromAUdsF190Reply() {
        assertArrayEquals(vin, VinMask.find(listOf(answer(0x7D1, 0x22, 0xF1, 0x90, bytes = byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte()) + vin))))
        assertArrayEquals(vin, VinMask.vinIn(byteArrayOf(0x62, 0xF1.toByte(), 0x90.toByte()) + vin, 20))
        // another identification id is not the VIN
        assertNull(VinMask.vinIn(byteArrayOf(0x62, 0xF1.toByte(), 0x87.toByte()) + vin, 20))
    }

    @Test fun refusedOrImplausibleRepliesGiveNoVin() {
        val bad = byteArrayOf(0x49, 0x02, 0x01) + "ABCDEFGH12345678O".toByteArray()
        assertNull(VinMask.find(listOf(answer(0x7E0, 9, 2, bytes = bad))))
        val refused = answer(0x7E0, 9, 2, bytes = byteArrayOf(0x49, 0x02, 0x01) + vin, outcome = Outcome.REFUSED)
        assertNull(VinMask.find(listOf(refused)))
        assertNull(VinMask.find(emptyList()))
    }

    @Test fun maskBlanksEveryOccurrenceInABlock() {
        val block = byteArrayOf(0x61, 1) + vin + byteArrayOf(5) + vin
        assertArrayEquals(byteArrayOf(0x61, 1) + x17 + byteArrayOf(5) + x17, VinMask.mask(block, vin))
        val clean = byteArrayOf(1, 2, 3)
        assertArrayEquals(clean, VinMask.mask(clean, vin))
    }

    @Test fun csvBytesColumnIsMasked() {
        val a = answer(0x7A0, 0x21, 1, bytes = byteArrayOf(0x61, 1) + vin)
        val csv = ("t_ms,module,request,outcome,code,declared,bytes,from\n" +
            "10,7A0,2101,ANSWERED,,19,${hex(a.bytes)},7A8\n" + "garbage row\n").toByteArray()
        val out = String(VinMask.maskCsv(csv, vin))
        assertTrue(out, out.contains("6101" + "58".repeat(17)))
        assertTrue(!out.contains(hex(vin)) && out.contains("garbage row\n") && out.startsWith("t_ms,"))
    }

    @Test fun rawLogMaskedWhereTheVinSpansFramesAndLayoutStays() {
        val payload = byteArrayOf(0x49, 0x02, 0x01) + vin // 20 bytes: 6 + 7 + 7
        val other = "7E98" + "0310AABBCCDDEEFF"
        val log = "# start_epoch_ms=1 port=usb\n" +
            "1 t7E88" + "1014" + hex(payload.copyOfRange(0, 6)) + "\n" +
            "2 t$other\n" +
            "3 t7E88" + "21" + hex(payload.copyOfRange(6, 13)) + "\n" +
            "4 t7E88" + "22" + hex(payload.copyOfRange(13, 20)) + "\n" +
            "5 t1238AABBCCDDEEFF00\n"
        val out = String(VinMask.maskRawLog(log.toByteArray(), vin))
        val want = "# start_epoch_ms=1 port=usb\n" +
            "1 t7E88" + "1014" + "490201" + "58".repeat(3) + "\n" +
            "2 t$other\n" +
            "3 t7E88" + "21" + "58".repeat(7) + "\n" +
            "4 t7E88" + "22" + "58".repeat(7) + "\n" +
            "5 t1238AABBCCDDEEFF00\n"
        assertEquals(want, out)
    }

    @Test fun rawLogWithoutTheVinIsUnchanged() {
        val log = "# h\n1 t7E88" + "1014" + "490201010203\n2 t7E88" + "21" + "04050607080910\n"
        assertEquals(log, String(VinMask.maskRawLog(log.toByteArray(), vin)))
    }

    private val payload = byteArrayOf(0x49, 0x02, 0x01) + vin // 20 bytes: 6 + 7 + 7

    private fun first(id: String = "t7E88") = "$id" + "1014" + hex(payload.copyOfRange(0, 6))
    private fun c1(id: String = "t7E88") = "$id" + "21" + hex(payload.copyOfRange(6, 13))
    private fun c2(id: String = "t7E88") = "$id" + "22" + hex(payload.copyOfRange(13, 20))

    /** The longest run of the VIN's characters that survives in the hex of [out]'s data. */
    private fun longestLeak(out: String): Int {
        var best = 0
        for (i in vin.indices) for (j in i + 1..vin.size) if (out.contains(hex(vin.copyOfRange(i, j)))) best = maxOf(best, j - i)
        return best
    }

    private fun log(vararg lines: String) = lines.withIndex().joinToString("") { (i, l) -> "${i + 1} $l\n" }

    @Test fun aReplyCutAfterTheFirstConsecutiveFrameLeaksNoRun() {
        val out = String(VinMask.maskRawLog(log(first(), c1()).toByteArray(), vin))
        assertTrue(out, longestLeak(out) < 6)
    }

    @Test fun aDroppedMiddleFrameLeaksNoRun() {
        val out = String(VinMask.maskRawLog(log(first(), c2()).toByteArray(), vin))
        assertTrue(out, longestLeak(out) < 6)
    }

    @Test fun aTwentyNineBitReplyIsMasked() {
        val id = "T18DAF1108"
        val out = String(VinMask.maskRawLog(log("${id}1014" + hex(payload.copyOfRange(0, 6)), "${id}21" + hex(payload.copyOfRange(6, 13)), "${id}22" + hex(payload.copyOfRange(13, 20))).toByteArray(), vin))
        assertTrue(out, longestLeak(out) < 6)
        assertTrue(out, out.contains("T18DAF1108" + "1014490201" + "585858"))
    }

    @Test fun aReplyOnAnIdOutsideTheDiagnosticRangeIsMasked() {
        val out = String(VinMask.maskRawLog(log(first("t1238"), c1("t1238"), c2("t1238")).toByteArray(), vin))
        assertTrue(out, longestLeak(out) < 6)
    }

    @Test fun csvRunsOfSixAreMasked() {
        val csv = ("t_ms,module,request,outcome,code,declared,bytes,from\n" +
            "1,7E0,0902,CUT_SHORT,,20,${hex(byteArrayOf(0x49, 0x02, 0x01) + vin.copyOfRange(0, 8))},\n").toByteArray()
        val out = String(VinMask.maskCsv(csv, vin))
        assertTrue(out, longestLeak(out) < 6)
    }

    @Test fun rawLogMaskedForSeveralVins() {
        val other = "ZYXWVUTS987654321".toByteArray()
        val log = "1 t7E88" + "21" + hex(vin.copyOfRange(2, 9)) + "\n2 t7E88" + "21" + hex(other.copyOfRange(2, 9)) + "\n"
        val out = String(ByteArrayOutputStream().also { VinMask.maskRawLog({ s -> s.write(log.toByteArray()) }, listOf(vin, other), it) }.toByteArray())
        assertEquals("1 t7E88" + "21" + "58".repeat(7) + "\n2 t7E88" + "21" + "58".repeat(7) + "\n", out)
    }
}
