package dev.cardiag.coach

import dev.cardiag.files.AtomicJsonFile
import kotlinx.serialization.Serializable
import java.io.File

/** Keeps the last practice of each lesson, and the latest lesson review, in one file. */
class LessonStore(file: File) {
    @Serializable
    private data class Kept(val records: Map<String, Practice> = emptyMap(), val review: LessonReview? = null)

    private val kept = AtomicJsonFile(file, Kept.serializer())

    fun last(id: String): Practice? = read().records[id]

    fun keep(p: Practice) {
        val k = read()
        write(k.copy(records = k.records + (p.lessonId to p)))
    }

    fun review(): LessonReview? = read().review

    /** Shows [r] until the next one; null clears it. */
    fun show(r: LessonReview?) = write(read().copy(review = r))

    /** Empty when there is no file, or it is damaged. */
    private fun read(): Kept = kept.read() ?: Kept()

    /** A write that fails (storage full, say) keeps nothing new. */
    private fun write(k: Kept) = kept.write(k)
}
