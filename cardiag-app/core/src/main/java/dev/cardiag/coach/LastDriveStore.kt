package dev.cardiag.coach

import dev.cardiag.files.AtomicJsonFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/** How often one habit showed over a trip. */
@Serializable
data class Tally(val chances: Int, val found: Int) {
    operator fun plus(other: Tally?) = if (other == null) this else Tally(chances + other.chances, found + other.found)
}

/** Keeps the last trip's tallies, by rule, in one file, for the next trip to be better than. */
class LastDriveStore(file: File) {
    private val kept = AtomicJsonFile(file, MapSerializer(String.serializer(), Tally.serializer()))

    /** Empty when there is none, or the file is damaged. */
    fun read(): Map<String, Tally> = kept.read().orEmpty()

    fun write(tallies: Map<String, Tally>) = kept.write(tallies)
}
