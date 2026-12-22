package dev.cardiag.coach

import dev.cardiag.files.AtomicJsonFile
import java.io.File

/** Keeps the last drive's summary in one file, apart from the drives, until the next drive starts. */
class SummaryStore(file: File) {
    private val kept = AtomicJsonFile(file, CoachSummary.serializer())

    /** Null when there is none, or the file is damaged. */
    fun read(): CoachSummary? = kept.read()

    /** A write that fails (storage full, say) keeps nothing; the summary is still shown until the app closes. */
    fun write(s: CoachSummary) = kept.write(s)

    fun clear() = kept.delete()
}
