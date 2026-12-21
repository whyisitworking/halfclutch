package dev.cardiag.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarCheckTest {
    private val verna = CarProfile.verna()
    private val check = CarCheck(verna)
    private fun hear(ids: List<Int>, fromMs: Long, toMs: Long) { for (t in fromMs until toMs step 10) for (id in ids) check.hear(id, t) }

    @Test fun knownOnceEveryTypeHasCome() {
        hear(verna.ids.dropLast(1), 0, 900)
        assertNull(check.known)
        hear(verna.ids, 900, 910)
        assertEquals(true, check.known)
    }

    /** Another model of the same make may send all the same types and more: its bytes may mean something else. */
    @Test fun oneTypeTooManyIsAnotherCar() {
        hear(verna.ids + 0x111, 0, 3_000)
        assertEquals(false, check.known)
    }

    @Test fun aLateStrangerStillCounts() {
        hear(verna.ids, 0, 1_000); assertEquals(true, check.known)
        check.hear(0x111, 1_010); assertEquals(false, check.known)
    }

    /** With the ignition coming on, some types may start later. */
    @Test fun aLateTypeStillMakesItKnown() {
        hear(verna.ids.take(5), 0, 5_000); assertEquals(false, check.known)
        hear(verna.ids, 5_000, 5_010); assertEquals(true, check.known)
    }

    @Test fun anotherTesterDoesNotMakeItAnotherCar() {
        hear(verna.ids + listOf(0x7DF, 0x7E0, 0x7E8, 0x18DAF110), 0, 1_000)
        assertEquals(true, check.known)
    }

    @Test fun aNewConnectionStartsOver() {
        hear(listOf(0x111), 0, 3_000); check.reset()
        assertNull(check.known)
        hear(verna.ids, 9_000, 9_010); assertEquals(true, check.known)
    }

    @Test fun fingerprintNeedsAKnownCar() {
        hear(verna.ids.dropLast(1), 0, 500)
        assertNull(check.fingerprint())
    }

    @Test fun fingerprintIsTheSameInAnyOrderAndDiffersForAnotherSet() {
        hear(verna.ids, 0, 1_000)
        val other = CarCheck(verna)
        for (id in verna.ids.reversed()) other.hear(id, 0)
        assertEquals(12, check.fingerprint()!!.length)
        assertEquals(check.fingerprint(), other.fingerprint())
        val fewer = CarCheck(verna)
        for (t in 0 until 3_000 step 10) for (id in verna.ids.dropLast(1)) fewer.hear(id, t.toLong())
        assertEquals(false, fewer.known)
        assertNotEquals(check.fingerprint(), fewer.fingerprint())
        val extra = CarCheck(verna)
        for (id in verna.ids) extra.hear(id, 0)
        extra.hear(0x18FEF100, 5)
        assertNotEquals(check.fingerprint(), extra.fingerprint()) // a 29-bit id counts too
    }

}
