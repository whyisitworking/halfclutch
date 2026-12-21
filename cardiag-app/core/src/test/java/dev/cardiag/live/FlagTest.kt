package dev.cardiag.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlagTest {
    /** The user's flags are drawn solid and without words; the app's own say what they mark (D41). */
    @Test fun aFlagWithoutWordsIsTheUsers() {
        assertTrue(markedByYou(1_000).byYou)
        assertFalse(Flag(1_000, "Fully warm").byYou)
    }
}
