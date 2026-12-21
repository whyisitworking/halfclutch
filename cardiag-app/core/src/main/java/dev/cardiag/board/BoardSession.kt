package dev.cardiag.board

import dev.cardiag.asking.Request
import java.io.IOException

/** How [BoardSession.run] ended: the four ways the link can drop that the phone can tell apart (D54), or [STOPPED] when it was let go. */
enum class LinkEnd {
    /** The phone's system said the board was pulled out. */
    UNPLUGGED,
    /** A read from the board failed. */
    READ_FAILED,
    /** A write to the board failed. */
    SEND_FAILED,
    /** The board stopped answering the phone's status checks. */
    NOT_ANSWERING,
    /** [BoardSession.stop] was called: the app let the board go. */
    STOPPED,
}

sealed interface OpenResult {
    data class Ready(val version: Int) : OpenResult
    data object NotOurBoard : OpenResult
    data class TooOld(val version: Int) : OpenResult
    data object Gone : OpenResult
}

/**
 * Talks to one board. It listens, and from firmware [ASKING_VERSION] it can also ask: [send] writes a [Request],
 * which cannot be made unless it is read-only (D2, D52), and the board's own guard checks it again. Only
 * [startAsking] lets the board transmit at all; [stopAsking] returns it to listening.
 */
class BoardSession(private val port: BoardPort, private val now: () -> Long) {
    private enum class Command(val text: String) { CLOSE("C"), NAME("N"), VERSION("V"), LISTEN("L"), FLAGS("F"), OPEN_TO_ASK("O") }

    private val buffer = ByteArray(16 * 1024)
    @Volatile private var stopped = false

    /** True when the opened board is new enough to be asked to send requests. */
    @Volatile var asks = false
        private set

    /** The thread inside [run], which owns the port while it runs. */
    @Volatile private var reader: Thread? = null

    private fun onReaderThread() {
        val t = reader
        check(t == null || t === Thread.currentThread()) { "requests are sent from the reader thread only" }
    }

    /** Makes sure this is our board, then starts listening. The USB identity alone is shared with other projects. */
    fun open(): OpenResult = try {
        asks = false
        send(Command.CLOSE)
        val quietAt = now() + SETTLE_MS
        while (now() < quietAt) read()
        val version = if (ask(Command.NAME) == NAME) ask(Command.VERSION)?.drop(1)?.toIntOrNull() else null
        when {
            version == null -> OpenResult.NotOurBoard
            version < OLDEST_VERSION -> OpenResult.TooOld(version)
            else -> { asks = version >= ASKING_VERSION; send(Command.LISTEN); OpenResult.Ready(version) }
        }
    } catch (_: IOException) {
        OpenResult.Gone
    }

    /**
     * Blocks until [stop], or until the board goes away or stops answering, and says which ([LinkEnd]). Calls [onStatus]
     * with the board's flags about once a second. [onTick] runs on this thread after every read; it is the only place
     * requests are sent from, and must not wait for a reply.
     */
    fun run(listener: BoardListener, onStatus: (Int) -> Unit, onTick: () -> Unit = {}): LinkEnd {
        var unanswered = 0
        val parser = SlcanParser(object : BoardListener by listener {
            override fun onReply(text: String) {
                val flags = if (text.length == 3 && text[0] == 'F') text.substring(1).toIntOrNull(16) else null
                if (flags != null) { unanswered = 0; onStatus(flags) } else listener.onReply(text)
            }
        })
        var askAt = now() + POLL_MS
        reader = Thread.currentThread()
        try {
            while (!stopped) {
                val n = try { port.read(buffer, READ_MS) } catch (_: IOException) { -1 }
                if (n < 0) return if (port.unplugged) LinkEnd.UNPLUGGED else if (stopped) LinkEnd.STOPPED else LinkEnd.READ_FAILED
                parser.feed(buffer, n)
                // stopped from another thread during the read: nothing more goes out, not even from the tick
                if (stopped) break
                onTick()
                if (now() >= askAt) {
                    if (unanswered++ == PATIENCE) return LinkEnd.NOT_ANSWERING
                    send(Command.FLAGS)
                    askAt = now() + POLL_MS
                }
            }
            return LinkEnd.STOPPED
        } catch (_: IOException) {
            // a write failed: pulled out meanwhile, or the write itself
            return if (port.unplugged) LinkEnd.UNPLUGGED else if (stopped) LinkEnd.STOPPED else LinkEnd.SEND_FAILED
        } finally {
            reader = null
        }
    }

    /** Lets the board transmit guarded requests. Needs [asks]. */
    fun startAsking() {
        check(asks) { "this board cannot ask" }
        onReaderThread()
        send(Command.OPEN_TO_ASK)
    }

    /** Back to listening only. */
    fun stopAsking() { onReaderThread(); send(Command.LISTEN) }

    /** Writes one request. Call only from the reader thread (from [run]'s onTick), after [startAsking]. */
    fun send(request: Request) {
        check(asks) { "this board cannot ask" }
        onReaderThread()
        port.write((request.slcan() + "\r").toByteArray(Charsets.US_ASCII))
    }

    fun stop() {
        stopped = true
    }

    /** [stop] was called: [run] is ending, and nothing more should be sent. */
    val stopping: Boolean get() = stopped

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

        /** Flag in the board's status: a request could not be put on the bus. */
        const val TX_FAULT = 0x80

        private const val NAME = "NCDG1"
        private const val OLDEST_VERSION = 1011
        /** The first firmware whose guard lets D52's services (06, 0A, 18, 19) through: an older board only listens. */
        const val ASKING_VERSION = 1014
        private const val SETTLE_MS = 100
        private const val ANSWER_MS = 1_000
        private const val READ_MS = 100
        private const val POLL_MS = 1_000

        /** Questions left unanswered before the board counts as hung. */
        private const val PATIENCE = 3
    }
}
