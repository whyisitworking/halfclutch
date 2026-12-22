package dev.cardiag.files

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * One value kept in a JSON file of its own, read and written whole ([writeAtomic]). Fields a later version adds are
 * skipped, and defaults are not written. Nothing here throws: a file that cannot be read is no value, and a write that
 * fails (storage full, say) keeps nothing new.
 */
internal class AtomicJsonFile<T>(private val file: File, private val serializer: KSerializer<T>) {
    /** Null when there is none, or the file is damaged. */
    fun read(): T? = try {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else null
    } catch (_: IllegalArgumentException) { // a SerializationException is one
        null
    } catch (_: IOException) {
        null
    }

    fun write(value: T) {
        try {
            writeAtomic(file, json.encodeToString(serializer, value).toByteArray())
        } catch (_: IOException) {
            File(file.parentFile, "${file.name}.new").delete()
        }
    }

    fun delete() { file.delete() }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
