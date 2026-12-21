package dev.cardiag.coach

import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Keeps the last drive's summary in one file, apart from the drives, until the next drive starts. */
class SummaryStore(private val file: File) {
    /** Null when there is none, or the file is damaged. */
    fun read(): CoachSummary? = try {
        if (file.exists()) json.decodeFromString<CoachSummary>(file.readText()) else null
    } catch (_: IllegalArgumentException) { // a SerializationException is one
        null
    } catch (_: IOException) {
        null
    }

    /** A write that fails (storage full, say) keeps nothing; the summary is still shown until the app closes. */
    fun write(s: CoachSummary) {
        val fresh = File(file.parentFile, "${file.name}.new")
        try {
            FileOutputStream(fresh).use { it.write(json.encodeToString(CoachSummary.serializer(), s).toByteArray()); it.fd.sync() }
            Files.move(fresh.toPath(), file.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
        } catch (_: IOException) {
            fresh.delete()
        }
    }

    fun clear() { file.delete() }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
