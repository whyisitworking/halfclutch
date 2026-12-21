package dev.cardiag.board

import dev.cardiag.asking.Request

/** A pretend car for tests: modules that answer, refuse, stay silent, ask for patience, stop short or answer on another id. */
class SimCar {
    sealed interface Answer {
        /** A positive reply, split into ISO-TP frames when longer than 7 bytes. */
        class Data(val bytes: List<Int>) : Answer
        /** 7F service nrc. */
        class Refuse(val nrc: Int) : Answer
        /** "Please wait" (7F service 78), then the real answer. */
        class Wait(val then: Data) : Answer
        /** Only the first frame of a long reply arrives. */
        class CutShort(val data: Data) : Answer
        /** The answer comes on a different id. */
        class Elsewhere(val id: Int, val data: Data) : Answer
        /** A long reply whose consecutive frames are spread over [overMs] after the first. */
        class Slow(val data: Data, val overMs: Long) : Answer
        data object Silent : Answer
    }

    class Module(val replyId: Int, val answers: MutableMap<String, Answer> = mutableMapOf()) {
        /** What it says to a request it has no answer for; null (the default) is silence. */
        var otherwise: Answer? = null
        /** Refuses every request it has no answer for with [nrc]. */
        fun refuseTheRest(nrc: Int) = apply { otherwise = Answer.Refuse(nrc) }
        /** The payload is written as hex, e.g. "2101"; the answer starts with the positive service byte. */
        fun answer(payload: String, vararg reply: Int) = apply { answers[payload] = Answer.Data(reply.toList()) }
        fun refuse(payload: String, nrc: Int) = apply { answers[payload] = Answer.Refuse(nrc) }
        fun silent(payload: String) = apply { answers[payload] = Answer.Silent }
        fun wait(payload: String, vararg reply: Int) = apply { answers[payload] = Answer.Wait(Answer.Data(reply.toList())) }
        fun cutShort(payload: String, vararg reply: Int) = apply { answers[payload] = Answer.CutShort(Answer.Data(reply.toList())) }
        fun slow(payload: String, overMs: Long, vararg reply: Int) = apply { answers[payload] = Answer.Slow(Answer.Data(reply.toList()), overMs) }
        fun elsewhere(payload: String, id: Int, vararg reply: Int) = apply { answers[payload] = Answer.Elsewhere(id, Answer.Data(reply.toList())) }
        /** D52: answers 19 02 FF with availability mask FF and each 3-byte [codes] with status 08 (confirmed), as ISO 14229-1 lays it out. */
        fun troubleCodes(vararg codes: Int) = answer("1902FF", 0x59, 0x02, 0xFF, *codes.flatMap { listOf(it shr 16, (it shr 8) and 0xFF, it and 0xFF, 0x08) }.toIntArray())
        /** D52: 06 00 with MIDs 01 and 02 supported, and their test results. */
        fun onBoardTests() = apply {
            answer("0600", 0x46, 0x00, 0xC0, 0x00, 0x00, 0x00)
            answer("0601", 0x46, 0x01, 0x0B, 0x24, 0x00, 0x10, 0x00, 0x00, 0x00, 0x20)
            answer("0602", 0x46, 0x02, 0x0B, 0x24, 0x00, 0x11, 0x00, 0x00, 0x00, 0x20)
        }
    }

    private val modules = mutableMapOf<Int, Module>()

    fun module(requestId: Int, replyId: Int = requestId + 8) = Module(replyId).also { modules[requestId] = it }

    /** What the board is given as `car`. A module that does not know a request stays silent. */
    val asBoardCar: (Request) -> List<TimedLine> = { request ->
        // 7DF goes to every module that answers the payload, each on its own reply id
        val asked = if (request.to == 0x7DF) modules.values else listOfNotNull(modules[request.to])
        asked.flatMap { module -> reply(module, request) }
    }

    private fun reply(module: Module, request: Request): List<TimedLine> {
        val hex = request.payload.joinToString("") { "%02X".format(it) }
        return when (val a = module.answers[hex] ?: module.otherwise) {
            null, Answer.Silent -> emptyList()
            is Answer.Data -> frames(module.replyId, a.bytes, 5)
            is Answer.Refuse -> frames(module.replyId, listOf(0x7F, request.service, a.nrc), 5)
            is Answer.Wait -> frames(module.replyId, listOf(0x7F, request.service, 0x78), 5) + frames(module.replyId, a.then.bytes, 205)
            is Answer.CutShort -> frames(module.replyId, a.data.bytes, 5).take(1)
            is Answer.Elsewhere -> frames(a.id, a.data.bytes, 5)
            is Answer.Slow -> frames(module.replyId, a.data.bytes, 5).let { f ->
                val gaps = (f.size - 1).coerceAtLeast(1)
                f.mapIndexed { i, line -> TimedLine(5 + a.overMs * i / gaps, line.text) }
            }
        }
    }

    private fun frames(id: Int, bytes: List<Int>, at: Long): List<TimedLine> {
        val chunks = if (bytes.size <= 7) {
            listOf(listOf(bytes.size) + bytes)
        } else {
            val first = listOf(0x10 or (bytes.size shr 8), bytes.size and 0xFF) + bytes.take(6)
            first.let { listOf(it) } + bytes.drop(6).chunked(7).mapIndexed { i, c -> listOf(0x20 or ((i + 1) and 0x0F)) + c }
        }
        return chunks.mapIndexed { i, c ->
            val padded = c + List(8 - c.size) { 0 }
            TimedLine(at + i, "t%03X8".format(id) + padded.joinToString("") { "%02X".format(it) })
        }
    }
}
