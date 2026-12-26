package dev.cardiag.ui

import dev.cardiag.drive.DriveInfo
import dev.cardiag.recording.DriveShape
import dev.cardiag.recording.PastDrive
import org.junit.Assert.assertEquals
import org.junit.Test

/** A drive's line begins on its page where the engine does on the others (D74), so what is empty above it is counted. */
class DriveLineTest {
    private fun blank(rpm: Float?, vararg marks: Long) = lineBlank(PastDrive(DriveInfo("1", 0, lengthMs = 900_000), rpm?.let { DriveShape(FloatArray(50) { _ -> it }, FloatArray(50)) }, null, marks.toList()))

    @Test fun countsWhatIsEmptyAboveTheLine() {
        assertEquals("as high as it goes", 10f, blank(3_000f), .01f)
        assertEquals("a quiet drive", 34 - 24 * .375f, blank(1_500f), .01f)
        assertEquals("no engine speed", 34f, blank(0f), .01f)
        assertEquals("a flag reaches the top", 1f, blank(1_500f, 4_000L), 0f)
        assertEquals("not worked out yet", 0f, blank(null), 0f)
    }
}
