package dev.cardiag.drive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a drive begins by itself (D71). */
class MovesOffTest {
    private val car = MovesOff()
    private var t = 100_000L
    private fun hears(rpm: Float?, kmh: Float?, afterMs: Long = 10): Boolean { t += afterMs; return car.moves(t, rpm, kmh) }

    @Test fun onlyWhenItMovesWithItsEngineRunning() {
        assertFalse("ignition on", hears(0f, 0f))
        assertFalse("warming up", hears(900f, 0f))
        assertFalse("the speed's jitter", hears(900f, 2f))
        assertFalse("pushed", hears(0f, 10f))
        assertFalse("nothing known", hears(null, null))
        assertTrue(hears(1_200f, 5f))
    }

    @Test fun onceSettledItWaitsForTheEngineToHaveBeenOff() {
        hears(1_200f, 8f); car.settle()
        assertFalse(hears(1_500f, 30f))
        assertFalse("a stop at a light is the same drive", hears(800f, 0f))
        assertFalse(hears(1_200f, 10f))
        assertFalse("a value missing is no engine off", hears(null, 10f))
        assertFalse(hears(1_200f, 10f))
        hears(0f, 0f)
        assertTrue(hears(1_200f, 10f))
    }

    @Test fun aCableOutForAMomentIsTheSameDriveAndALongSilenceAnother() {
        hears(1_200f, 8f); car.settle()
        assertFalse(hears(1_500f, 30f, afterMs = 59_000))
        assertTrue(hears(1_500f, 30f, afterMs = 61_000))
    }

    @Test fun itCanBeAskedAnew() {
        hears(1_200f, 8f); car.settle(); car.again()
        assertTrue(hears(1_200f, 8f))
    }
}
