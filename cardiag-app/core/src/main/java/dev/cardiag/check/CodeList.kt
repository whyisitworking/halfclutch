package dev.cardiag.check

import dev.cardiag.asking.Answer
import dev.cardiag.asking.Outcome
import java.util.Locale

/**
 * The trouble codes one reply lists, in its order. [whole] is false when the reply came broken, or says it has more codes
 * than could be read: then nothing can be concluded from a code that is not here.
 */
internal class CodeList(val codes: List<Listed>, val whole: Boolean) {
    data class Listed(val code: String, val sureness: Sureness)

    companion object {
        /**
         * The reply to 03, 07 or 0A: on CAN `43`, how many codes, then two bytes each (ISO 15031-5). A reply without the
         * count, as on older buses, has an even number of bytes after the service. Pairs of zeros only fill the reply up.
         * Null when no list came: silence, a refusal, never sent, or another module's reply.
         */
        fun standard(answer: Answer, sureness: Sureness): CodeList? {
            if (!came(answer)) return null
            val body = maxOf(answer.declared, answer.bytes.size) - 1
            val counted = body % 2 == 1
            return read(answer, counted, size = 2) { sureness }
        }

        /** The reply to `18 00 FF 00`: `58`, how many codes, then two bytes and a status byte each (ISO 14230-3). */
        fun byStatus(answer: Answer): CodeList? {
            if (!came(answer)) return null
            return read(answer, counted = answer.declared > 1, size = 3) { status -> sureness(status) }
        }

        /** Whether the asked module's list came, if only a part of it. */
        private fun came(a: Answer) = a.outcome == Outcome.ANSWERED || a.outcome == Outcome.CUT_SHORT || a.outcome == Outcome.GAP

        private inline fun read(answer: Answer, counted: Boolean, size: Int, sureness: (Int) -> Sureness?): CodeList {
            val b = answer.bytes
            val codes = ArrayList<Listed>()
            var listed = 0
            var i = if (counted) 2 else 1
            while (i + size <= b.size) {
                val high = b[i].toInt() and 0xFF
                val low = b[i + 1].toInt() and 0xFF
                if (high != 0 || low != 0) {
                    listed++
                    sureness(b[i + size - 1].toInt() and 0xFF)?.let { codes += Listed(name(high, low), it) }
                }
                i += size
            }
            val said = if (counted) b.getOrNull(1)?.let { it.toInt() and 0xFF } else listed
            return CodeList(codes, whole = answer.outcome == Outcome.ANSWERED && said == listed)
        }

        /** Two bytes as a code is written (SAE J2012): two bits for the letter, two for the first digit, then three hex digits. */
        private fun name(high: Int, low: Int) = "%c%d%X%02X".format(Locale.ROOT, "PCBU"[high shr 6], (high shr 4) and 3, high and 0x0F, low)

        /**
         * KWP2000's status of a code (ISO 14230-3): bit 5 says it is stored, bit 7 that it lights the warning light. A code
         * listed with neither was noticed and is not confirmed. Status 0 says it was not detected: no problem, so null.
         */
        private fun sureness(status: Int): Sureness? = when {
            status == 0 -> null
            status and (STORED or LIGHT) != 0 -> Sureness.STORED
            else -> Sureness.PENDING
        }

        private const val STORED = 0x20
        private const val LIGHT = 0x80
    }
}
