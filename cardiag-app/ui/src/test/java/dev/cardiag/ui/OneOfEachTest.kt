package dev.cardiag.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Sizes are named in Type only, and days and times are written by Formats only (M3, item 10). */
class OneOfEachTest {
    private val ui = File("src/main/java/dev/cardiag/ui")
    private val app = File("../app/src/main/java/dev/cardiag")

    private fun sources(root: File) = root.walk().filter { it.extension == "kt" }.toList()

    /** Lines, other than imports, that match [pattern], in [files] but those named in [except]. */
    private fun found(files: List<File>, pattern: Regex, vararg except: String) = files.filter { it.name !in except }.flatMap { f ->
        f.readLines().mapIndexedNotNull { i, line -> "${f.name}:${i + 1}".takeIf { !line.trimStart().startsWith("import ") && pattern.containsMatchIn(line) } }
    }

    @Test fun theSourcesAreFound() {
        assertTrue(sources(ui).any { it.name == "Parts.kt" })
        assertTrue(sources(app).any { it.name == "CardiagApp.kt" })
    }

    @Test fun noSizeIsSetOutsideType() = assertEquals(emptyList<String>(), found(sources(ui), Regex("""\.sp\b"""), "Parts.kt"))

    /** The share file's name is not shown on a screen; it moves to share/ with the rest of sharing (item 7). */
    @Test fun noDayOrTimeIsFormattedOutsideFormats() =
        assertEquals(emptyList<String>(), found(sources(ui) + sources(app), Regex("""\b(DateTimeFormatter|DateFormat|SimpleDateFormat)\b"""), "Formats.kt", "DriveShares.kt"))
}
