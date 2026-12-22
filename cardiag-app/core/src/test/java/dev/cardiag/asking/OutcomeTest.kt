package dev.cardiag.asking

import org.junit.Assert.assertEquals
import org.junit.Test

class OutcomeTest {
    /** One meaning everywhere (a scan's sweep, a drive's questions and its back-off): did something of the module's reply come? */
    @Test fun aReplyCameForEveryOutcomeWithSomethingFromTheModule() {
        assertEquals(
            setOf(Outcome.ANSWERED, Outcome.REFUSED, Outcome.CUT_SHORT, Outcome.GAP, Outcome.OTHER_ID),
            Outcome.entries.filter { it.replyCame }.toSet(),
        )
    }
}
