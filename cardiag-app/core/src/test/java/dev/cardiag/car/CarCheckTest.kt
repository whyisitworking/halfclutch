package dev.cardiag.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarCheckTest {
    private val verna = CarProfile.verna()
    private val check = CarCheck(verna)
    private fun hear(ids: List<Int>, fromMs: Long, toMs: Long) { for (t in fromMs until toMs step 10) for (id in ids) check.hear(id, t) }

    @Test fun knownOnceEveryTypeHasCome() {
        hear(verna.ids.dropLast(1), 0, 900)
        assertNull(check.known); assertEquals(emptyList<Int>(), check.rows)
        hear(verna.ids, 900, 910)
        assertEquals(true, check.known); assertEquals(verna.ids, check.rows)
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
        assertEquals(true, check.known); assertEquals(verna.ids, check.rows)
    }

    @Test fun showsTheMostFrequentTypesOfAnotherCar() {
        val fast = List(20) { 0x200 + it }
        for (t in 0L until 3_000 step 10) { if (t % 100 == 0L) check.hear(0x100, t); fast.forEach { check.hear(it, t) } }
        assertEquals(CarCheck.MOST_ROWS, check.rows.size)
        assertEquals("by number among equals", check.rows.sorted(), check.rows)
        assertEquals("the slow one gives way", false, 0x100 in check.rows)
    }

    @Test fun aQuietCarGetsARowForEachNewType() {
        hear(listOf(0x300, 0x100), 0, 3_000)
        assertEquals(listOf(0x100, 0x300), check.rows)
        check.hear(0x050, 3_000); check.hear(0x050, 3_010); check.hear(0x18FEF100, 3_020)
        assertEquals("those already shown stay where they are", listOf(0x100, 0x300, 0x050), check.rows)
    }

    @Test fun aNewConnectionStartsOver() {
        hear(listOf(0x111), 0, 3_000); check.reset()
        assertNull(check.known)
        hear(verna.ids, 9_000, 9_010); assertEquals(true, check.known)
    }
}
