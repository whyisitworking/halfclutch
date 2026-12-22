package dev.cardiag.check

import kotlinx.serialization.json.Json

/**
 * Plain names for the trouble codes whose meaning the standard (SAE J2012) fixes for every car, read from
 * `trouble-codes.json`. A maker's own codes mean something else in each make, so they have no name here.
 */
internal class CodeNames(val names: Map<String, String>) {
    /** Null when the meaning is not known. */
    fun of(code: String): String? = names[code]

    companion object {
        fun load(): CodeNames {
            val text = checkNotNull(CodeNames::class.java.getResource("/trouble-codes.json")).readText()
            return CodeNames(Json.decodeFromString<Map<String, String>>(text))
        }
    }
}
