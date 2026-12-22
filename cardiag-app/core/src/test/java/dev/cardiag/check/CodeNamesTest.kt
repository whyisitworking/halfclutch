package dev.cardiag.check

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeNamesTest {
    private val names = CodeNames.load()

    /** SAE J2012: the ranges whose meaning is the same in every car. */
    private val generic = Regex("P0[0-9A-F]{3}|P2[0-9A-F]{3}|P3[4-9A-F][0-9A-F]{2}|[CBU]0[0-9A-F]{3}")

    @Test fun everyEntryIsAGenericCodeWithAShortName() {
        assertTrue("${names.names.size}", names.names.size >= 150)
        for ((code, name) in names.names) {
            assertTrue(code, generic.matches(code))
            assertTrue("$code: $name", name.isNotBlank() && name == name.trim() && name.length <= 60 && !name.endsWith("."))
        }
    }

    @Test fun someOfThem() {
        assertEquals("Exhaust recirculation (EGR) is too low", names.of("P0401"))
        assertEquals("Boost pressure is too low", names.of("P0299"))
        assertEquals("Fuel pressure (rail or system) is too low", names.of("P0087"))
    }

    @Test fun aMakersOwnCodeHasNoName() {
        for (code in listOf("P1188", "P3000", "P3399", "C1234", "B1602", "U1000")) assertNull(code, names.of(code))
    }
}
