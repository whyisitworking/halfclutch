package dev.cardiag.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LastDriveStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { folder.root.resolve("last-drive.json") }

    @Test fun roundTrip() {
        val store = LastDriveStore(file)
        assertEquals(emptyMap<String, Tally>(), store.read())
        store.write(mapOf("riding-clutch" to Tally(66, 24)))
        assertEquals(mapOf("riding-clutch" to Tally(66, 24)), LastDriveStore(file).read())
    }

    @Test fun damagedFileIsEmpty() {
        file.writeText("{\"riding-clutch\": {\"chan")
        assertEquals(emptyMap<String, Tally>(), LastDriveStore(file).read())
    }

    /** Only habits that can be compared, with chances, and only of a drive long enough to go by. */
    @Test fun whatADriveKeeps() {
        val rules = RuleBook.load().rules
        fun outcome(runningMs: Long) = DriveOutcome(0, runningMs, "", emptyList(), rules.map { RuleTally(it, if (it.id == "straining") 0 else 12, 3, emptyMap()) })
        val kept = Trip(outcome(3 * 60_000L)).kept()!!
        assertEquals(rules.filter { it.habit != null && it.id != "straining" }.map { it.id }.toSet(), kept.keys)
        assertEquals(Tally(12, 3), kept["riding-clutch"])
        assertNull(Trip(outcome(3 * 60_000L - 1)).kept())
        // two short halves make a trip long enough, counted together
        val whole = Trip(outcome(2 * 60_000L), Trip(outcome(2 * 60_000L)))
        assertEquals(Tally(24, 6), whole.kept()!!["riding-clutch"])
    }
}
