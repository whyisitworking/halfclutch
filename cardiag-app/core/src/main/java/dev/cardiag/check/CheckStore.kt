package dev.cardiag.check

import dev.cardiag.files.AtomicJsonFile
import java.io.File

/** Keeps the last finished check in one small file, apart from drives and scans, so no share ever takes it. No VIN is in it. */
class CheckStore(file: File) {
    private val kept = AtomicJsonFile(file, EngineCheck.serializer())

    /** Null when there is none, or the file is damaged. */
    fun read(): EngineCheck? = kept.read()

    /** A write that fails (storage full, say) keeps nothing new. */
    fun write(check: EngineCheck) = kept.write(check)
}
