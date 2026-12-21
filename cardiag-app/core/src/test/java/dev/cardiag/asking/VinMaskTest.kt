package dev.cardiag.asking

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
        val log = "# h\n1 t7E88" + "1014" + "490201414243\n2 t7E88" + "21" + "44454647484950\n"
        assertEquals(log, String(VinMask.maskRawLog(log.toByteArray(), vin)))
    }
}
