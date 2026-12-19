package dev.cardiag.board

import java.io.IOException

sealed interface OpenResult {
    data class Ready(val version: Int) : OpenResult
    data object NotOurBoard : OpenResult
    data class TooOld(val version: Int) : OpenResult
    data object Gone : OpenResult
}

/**
 * Talks to one board. Listen-only: the only commands it can send are the five in [Command],
 * none of which puts a frame on the car's bus (D2).
 */
class BoardSession(private val port: BoardPort, private val now: () -> Long) {
    private enum class Command(val text: String) { CLOSE("C"), NAME("N"), VERSION("V"), LISTEN("L"), FLAGS("F") }

    private val buffer = ByteArray(16 * 1024)
    @Volatile private var stopped = false

    /** Makes sure this is our board, then starts listening. The USB identity alone is shared with other projects. */
    fun open(): OpenResult = try {
        send(Command.CLOSE)
        val quietAt = now() + SETTLE_MS
        while (now() < quietAt) read()
        val version = if (ask(Command.NAME) == NAME) ask(Command.VERSION)?.drop(1)?.toIntOrNull() else null
        when {
            version == null -> OpenResult.NotOurBoard
            version < OLDEST_VERSION -> OpenResult.TooOld(version)
            else -> { send(Command.LISTEN); OpenResult.Ready(version) }
        }
    } catch (_: IOException) {
        OpenResult.Gone
    }

    /**
     * Blocks until [stop], or until the board goes away or stops answering. Calls [onStatus] with the
     * board's flags about once a second.
     */
    fun run(listener: BoardListener, onStatus: (Int) -> Unit) {
        var unanswered = 0
        val parser = SlcanParser(object : BoardListener by listener {
            override fun onReply(text: String) {
                val flags = if (text.length == 3 && text[0] == 'F') text.substring(1).toIntOrNull(16) else null
                if (flags != null) { unanswered = 0; onStatus(flags) } else listener.onReply(text)
            }
        })
        var askAt = now() + POLL_MS
        try {
            while (!stopped) {
                val n = port.read(buffer, READ_MS)
                if (n < 0) return
                parser.feed(buffer, n)
                if (now() >= askAt) {
                    if (unanswered++ == PATIENCE) return
                    send(Command.FLAGS)
                    askAt = now() + POLL_MS
                }
            }
        } catch (_: IOException) {
            // the board went away while being written to
        }
    }

    fun stop() {
        stopped = true
    }

    private fun read(): Int {
        val n = port.read(buffer, READ_MS)
        if (n < 0 || stopped) throw IOException("gone")
        return n
    }

    private fun send(command: Command) = port.write((command.text + "\r").toByteArray(Charsets.US_ASCII))

    private fun ask(command: Command): String? {
        var answer: String? = null
        val parser = SlcanParser(object : BoardListener {
            override fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int) = Unit
            override fun onReply(text: String) { if (answer == null && text.startsWith(command.text)) answer = text }
            override fun onRefused() = Unit
            override fun onDamaged() = Unit
        })
        send(command)
        val giveUp = now() + ANSWER_MS
        while (answer == null && now() < giveUp) {
            parser.feed(buffer, read())
        }
        return answer
    }

    companion object {
        /** Flag in the board's status: it dropped messages since the last time it was asked. */
        const val DROPPED = 0x01

        private const val NAME = "NCDG1"
        private const val OLDEST_VERSION = 1011
        private const val SETTLE_MS = 100
        private const val ANSWER_MS = 1_000
        private const val READ_MS = 100
        private const val POLL_MS = 1_000

        /** Questions left unanswered before the board counts as hung. */
        private const val PATIENCE = 3
    }
}
