package dev.cardiag.asking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RequestTest {
    /**
     * D2's services and D52's four (06, 0A, 18, 19), as firmware/tests/shared/read-only-services.txt lists them;
     * firmware/core/guard.c is the authority. Gradle runs this in cardiag-app/core/.
     */
    private val readOnly: List<Int> = File("../../firmware/tests/shared/read-only-services.txt").readLines()
        .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.map { it.toInt(16) }

    @Test fun theReadOnlyServicesAreTheFirmwaresList() {
        assertTrue(readOnly.isNotEmpty())
        assertEquals(readOnly.size, readOnly.toSet().size)
        assertEquals(readOnly.toSet(), Request.READ_ONLY)
    }

    @Test fun makesTheBoardsLine() {
        assertEquals("t7E080221010000000000", Request.of(0x7E0, 0x21, 0x01)!!.slcan())
        assertEquals("t7DF80201000000000000", Request.of(0x7DF, 0x01, 0x00)!!.slcan())
    }

    @Test fun refusesEveryServiceThatCouldChangeTheCar() {
        for (service in listOf(0x04, 0x08, 0x10, 0x11, 0x14, 0x17, 0x27, 0x28, 0x2E, 0x2F, 0x31, 0x34, 0x3B, 0x3D, 0x3E, 0x85)) {
            assertNull("$service", Request.of(0x7E0, service, 0x01))
            assertNull("$service", Request.of(0x7DF, service, 0xFF, 0xFF, 0xFF))
        }
    }

    @Test fun theFourD52ServicesAreMade() {
        assertEquals("t7E080206000000000000", Request.of(0x7E0, 0x06, 0x00)!!.slcan())
        assertEquals("t7DF8010A000000000000", Request.of(0x7DF, 0x0A)!!.slcan())
        assertEquals("t7D18041802FF00000000", Request.of(0x7D1, 0x18, 0x02, 0xFF, 0x00)!!.slcan())
        assertEquals("t7F78061904123456FF00", Request.of(0x7F7, 0x19, 0x04, 0x12, 0x34, 0x56, 0xFF)!!.slcan())
    }

    @Test fun refusesIdsOutsideTheModuleRange() {
        assertNull(Request.of(0x6FF, 0x21, 0x01))
        assertNull(Request.of(0x7F8, 0x21, 0x01))
    }

    @Test fun refusesTheWrongNumberOfBytes() {
        assertNull(Request.of(0x7E0))
        assertNull(Request.of(0x7E0, 0x21, 1, 2, 3, 4, 5, 6, 7))
        assertNotNull(Request.of(0x7E0, 0x21, 1, 2, 3, 4, 5, 6))
        assertNull(Request.of(0x7E0, 0x21, 256))
    }

    @Test fun acceptsTheWholeModuleRangeAndBroadcast() {
        assertNotNull(Request.of(0x700, 0x01, 0x00))
        assertNotNull(Request.of(0x7DF, 0x01, 0x00))
    }

    @Test fun nothingThatIsMadeCanBeUnsafe() {
        var made = 0
        for (service in 0..255) for (id in 0..0x7FF) {
            val r = Request.of(id, service, 0) ?: continue
            made++
            assertTrue(r.service in readOnly)
            assertTrue(id in 0x700..0x7F7 || id == 0x7DF)
            assertEquals(21, r.slcan().length)
        }
        assertEquals(readOnly.size * 0xF8, made)
    }

    @Test fun aRequestCannotBeChangedAfterItIsMade() {
        val r = Request.of(0x7E0, 0x21, 0x01)!!
        r.payload[0] = 0x27
        assertEquals(0x21, r.service)
        assertEquals("t7E080221010000000000", r.slcan())
        assertEquals(0x21, r.payload[0].toInt())
    }
}
