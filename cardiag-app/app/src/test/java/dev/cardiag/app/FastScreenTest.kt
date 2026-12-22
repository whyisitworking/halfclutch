package dev.cardiag.app

import org.junit.Assert.assertEquals
import org.junit.Test

class FastScreenTest {
    /** The user's phone. */
    private val modes = listOf(
        ScreenMode(1, 1440, 3168, 120f), ScreenMode(2, 1440, 3168, 60f), ScreenMode(3, 1440, 3168, 90f),
        ScreenMode(4, 1080, 2376, 120f), ScreenMode(5, 1080, 2376, 60f),
    )

    @Test fun theFastestAtTheSameSize() {
        assertEquals(1, fastest(modes[1], modes).id)
        assertEquals(4, fastest(modes[4], modes).id)
    }

    @Test fun alreadyTheFastestStays() = assertEquals(1, fastest(modes[0], modes).id)

    @Test fun aScreenWithOneModeKeepsIt() = assertEquals(7, fastest(ScreenMode(7, 720, 1600, 60f), listOf(ScreenMode(7, 720, 1600, 60f))).id)
}
