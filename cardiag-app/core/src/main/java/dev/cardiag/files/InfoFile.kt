package dev.cardiag.files

import kotlinx.serialization.KSerializer
import java.io.File
import java.io.IOException

/**
 * A drive's or a scan's notes (drive.json, scan.json) in the notes' JSON ([storedJson]), written whole ([writeAtomic]).
 * Reading never throws: notes that are missing or damaged are none, and can be rebuilt. Writing throws as storage does,
 * for the writer to handle.
 */
internal class InfoFile<T>(val file: File, private val serializer: KSerializer<T>) {
    fun read(): T? = try {
        storedJson.decodeFromString(serializer, file.readText())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null // a SerializationException is one
    }

    fun write(value: T) = writeAtomic(file, storedJson.encodeToString(serializer, value).toByteArray())
}
