package dev.cardiag.coach

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Keeps the last practice of each lesson, and the latest lesson review, in one file. */
class LessonStore(private val file: File) {
    @Serializable
    private data class Kept(val records: Map<String, Practice> = emptyMap(), val review: LessonReview? = null)

    fun last(id: String): Practice? = read().records[id]

    fun keep(p: Practice) {
        val kept = read()
        write(kept.copy(records = kept.records + (p.lessonId to p)))
    }

    fun review(): LessonReview? = read().review

    /** Shows [r] until the next one; null clears it. */
    fun show(r: LessonReview?) = write(read().copy(review = r))

    /** Empty when there is no file, or it is damaged. */
    private fun read(): Kept = try {
        if (file.exists()) json.decodeFromString<Kept>(file.readText()) else Kept()
    } catch (_: IllegalArgumentException) { // a SerializationException is one
        Kept()
    } catch (_: IOException) {
        Kept()
    }

    /** A write that fails (storage full, say) keeps nothing new. */
    private fun write(k: Kept) {
        val fresh = File(file.parentFile, "${file.name}.new")
        try {
            FileOutputStream(fresh).use { it.write(json.encodeToString(Kept.serializer(), k).toByteArray()); it.fd.sync() }
            Files.move(fresh.toPath(), file.toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
        } catch (_: IOException) {
            fresh.delete()
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
